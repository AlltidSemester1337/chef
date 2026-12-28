// Moves Cloud Storage objects to another bucket and points the database at them (CHE-97).
// Copies and rewrites only; nothing here deletes. Nothing here prints user data, IDs or URLs.
import { closeSync, existsSync, fsyncSync, mkdirSync, openSync, readFileSync, realpathSync, writeSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { isDeepStrictEqual } from 'node:util';
import { DocumentReference, FieldPath, GeoPoint, Timestamp } from 'firebase-admin/firestore';
import { collectionKey } from './transform.js';

const isMap = (v) => v !== null && typeof v === 'object' && [Object.prototype, null].includes(Object.getPrototypeOf(v));

// ---------------------------------------------------------------- objects

/** The two URL forms stored in the database. The bucket name is the only part that differs. */
function urlPrefixes(bucket) {
  return [
    `https://firebasestorage.googleapis.com/v0/b/${bucket}/o/`,
    `https://storage.googleapis.com/${bucket}/`
  ];
}

function describeObject(metadata) {
  return {
    generation: metadata.generation,
    size: String(metadata.size),
    md5Hash: metadata.md5Hash,
    crc32c: metadata.crc32c,
    contentType: metadata.contentType,
    cacheControl: metadata.cacheControl,
    contentDisposition: metadata.contentDisposition,
    contentEncoding: metadata.contentEncoding,
    contentLanguage: metadata.contentLanguage,
    custom: { ...metadata.metadata },
    // Public reading of storage.googleapis.com URLs is a per-object ACL in this project.
    isPublic: (metadata.acl ?? []).some((entry) => entry.entity === 'allUsers')
  };
}

/** name → description of every object in the bucket; null when the bucket does not exist. */
export async function listObjects(bucket) {
  try {
    const [files] = await bucket.getFiles({ projection: 'full' });
    return new Map(files.map((file) => [file.name, describeObject(file.metadata)]));
  } catch (error) {
    if (error.code === 404) return null;
    throw error;
  }
}

const sameContent = (a, b) =>
  a.size === b.size && a.crc32c === b.crc32c && (!a.md5Hash || !b.md5Hash || a.md5Hash === b.md5Hash);

/** Attributes that must survive the copy. Firebase may add a download token to an object that had none. */
function sameAttributes(source, target) {
  const custom = { ...target.custom };
  if (!source.custom.firebaseStorageDownloadTokens) delete custom.firebaseStorageDownloadTokens;
  const pick = (o) => [o.contentType, o.cacheControl, o.contentDisposition, o.contentEncoding, o.contentLanguage];
  return isDeepStrictEqual(pick(source), pick(target)) && isDeepStrictEqual(source.custom, custom);
}

export function planCopy(source, target) {
  const plan = { copy: [], publish: [], identical: [], conflicts: [], onlyInTarget: 0 };
  for (const [name, object] of source) {
    const existing = target.get(name);
    if (!existing) plan.copy.push(name);
    else if (!sameContent(object, existing) || !sameAttributes(object, existing)) plan.conflicts.push(name);
    else if (object.isPublic && !existing.isPublic) plan.publish.push(name);
    else plan.identical.push(name);
  }
  plan.onlyInTarget = [...target.keys()].filter((name) => !source.has(name)).length;
  return plan;
}

/** Copies what is missing. An existing object is never overwritten. */
export async function copyObjects(from, to, source, plan) {
  const makePublic = (name) => to.file(name).acl.add({ entity: 'allUsers', role: 'READER' });
  for (const name of plan.copy) {
    const { generation, isPublic } = source.get(name);
    await from
      .file(name, { generation })
      .copy(to.file(name), { preconditionOpts: { ifGenerationMatch: 0 } });
    if (isPublic) await makePublic(name);
  }
  for (const name of plan.publish) await makePublic(name);
}

// ---------------------------------------------------------------- URLs

const escapeRegExp = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/**
 * 'ready': the object can be served from the target. 'pending': not copied there yet (or different).
 * 'broken': in neither bucket. `target` and `source` are results of listObjects.
 */
export function objectStatus(source, target) {
  return (name) => {
    const original = source.get(name);
    const copy = target.get(name);
    if (copy && (!original || sameContent(original, copy))) return 'ready';
    return original ? 'pending' : 'broken';
  };
}

/**
 * Replaces the bucket in every download URL whose object is ready in the target. Works on a string
 * that is a URL as well as on text that contains URLs. `count` is called once per reference.
 */
export function rewriteText(text, from, to, statusOf, count = () => {}) {
  if (!text.includes(from)) return text;
  const prefixes = urlPrefixes(from);
  const replacements = urlPrefixes(to);
  const pattern = new RegExp(`(${prefixes.map(escapeRegExp).join('|')})([^\\s"'<>()\\[\\]?#]+)`, 'g');
  let found = 0;
  const result = text.replace(pattern, (match, prefix, path) => {
    found += 1;
    let status = 'broken';
    try {
      // Punctuation after a URL in running text is not part of the object name.
      status = statusOf(decodeURIComponent(path.replace(/[.,;:!]+$/, '')));
    } catch (error) {
      if (!(error instanceof URIError)) throw error;
    }
    count(status);
    return status === 'ready' ? replacements[prefixes.indexOf(prefix)] + path : match;
  });
  // Named the bucket in some other way (gs://, another host): reported, never changed.
  if (!found) count('unrecognised');
  return result;
}

/** Applies `change` to every string in a Firestore value; returns the same value if nothing changed. */
function mapStrings(value, change) {
  if (typeof value === 'string') return change(value);
  if (Array.isArray(value)) {
    const out = value.map((item) => mapStrings(item, change));
    return out.some((item, i) => item !== value[i]) ? out : value;
  }
  if (isMap(value)) {
    const entries = Object.entries(value).map(([key, item]) => [key, mapStrings(item, change)]);
    return entries.some(([key, item]) => item !== value[key]) ? Object.fromEntries(entries) : value;
  }
  return value;
}

/** Top-level fields that would change, as [key, newValue] pairs. */
function changedFields(data, change) {
  return Object.entries(data)
    .map(([key, value]) => [key, value, mapStrings(value, change)])
    .filter(([, before, after]) => after !== before)
    .map(([key, , after]) => [key, after]);
}

// ---------------------------------------------------------------- database

/** Every document, including subcollections of documents that no longer exist. */
export async function readDatabase(db) {
  const documents = [];
  async function visit(collection) {
    const refs = await collection.listDocuments();
    for (let i = 0; i < refs.length; i += 100) {
      for (const snapshot of await db.getAll(...refs.slice(i, i + 100))) {
        if (snapshot.exists) documents.push({ path: snapshot.ref.path, data: snapshot.data() });
        for (const sub of await snapshot.ref.listCollections()) await visit(sub);
      }
    }
  }
  for (const collection of await db.listCollections()) await visit(collection);
  return documents;
}

/** Counts references to the `from` bucket, per collection and status. */
export function scanReferences(documents, from, to, statusOf) {
  const counts = {};
  const ready = [];
  for (const { path, data } of documents) {
    const key = collectionKey(path);
    let rewritable = false;
    mapStrings(data, (text) => {
      rewriteText(text, from, to, statusOf, (status) => {
        counts[key] ??= {};
        counts[key][status] = (counts[key][status] ?? 0) + 1;
        rewritable ||= status === 'ready';
      });
      return text;
    });
    if (rewritable) ready.push(path);
  }
  return { counts, ready };
}

/**
 * Rewrites each document in a transaction, from what it holds at that moment, and updates only the
 * fields that hold a rewritten URL. Returns the number of documents changed.
 */
export async function rewriteDocuments(db, paths, from, to, statusOf) {
  let changed = 0;
  for (const path of paths) {
    const ref = db.doc(path);
    const updated = await db.runTransaction(async (transaction) => {
      const snapshot = await transaction.get(ref);
      if (!snapshot.exists) return false;
      const fields = changedFields(snapshot.data(), (text) => rewriteText(text, from, to, statusOf));
      if (!fields.length) return false;
      transaction.update(ref, ...fields.flatMap(([key, value]) => [new FieldPath(key), value]));
      return true;
    });
    if (updated) changed += 1;
  }
  return changed;
}

// ---------------------------------------------------------------- backup

/** Plain JSON that keeps the Firestore types apart. */
function encode(value) {
  if (value instanceof Timestamp) {
    return { __type: 'timestamp', seconds: value.seconds, nanoseconds: value.nanoseconds };
  }
  if (value instanceof GeoPoint) return { __type: 'geopoint', latitude: value.latitude, longitude: value.longitude };
  if (value instanceof DocumentReference) return { __type: 'reference', path: value.path };
  if (value instanceof Uint8Array) return { __type: 'bytes', base64: Buffer.from(value).toString('base64') };
  if (typeof value === 'number' && !Number.isFinite(value)) return { __type: 'number', value: String(value) };
  if (Array.isArray(value)) return value.map(encode);
  if (isMap(value)) return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, encode(v)]));
  return value;
}

/** A backup holds user data: refuse any folder inside a git working tree. */
export function assertOutsideRepo(dir) {
  let existing = resolve(dir);
  while (!existsSync(existing)) existing = dirname(existing);
  for (let current = realpathSync(existing); ; current = dirname(current)) {
    if (existsSync(join(current, '.git'))) {
      throw new Error('The backup folder is inside a git working tree. Choose a folder outside every repository.');
    }
    if (dirname(current) === current) return;
  }
}

/** Writes all documents to a new file and reads it back. Throws unless it holds them all, and at least one. */
export function writeBackup(dir, documents) {
  assertOutsideRepo(dir);
  if (!documents.length) throw new Error('The database has no documents: refusing to continue without a backup.');
  mkdirSync(dir, { recursive: true, mode: 0o700 });
  const file = join(resolve(dir), `firestore-backup-${new Date().toISOString().replace(/[:.]/g, '-')}.json`);
  const body = JSON.stringify(documents.map(({ path, data }) => ({ path, data: encode(data) })));
  const handle = openSync(file, 'wx', 0o600);
  try {
    writeSync(handle, body);
    fsyncSync(handle);
  } finally {
    closeSync(handle);
  }
  if (JSON.parse(readFileSync(file, 'utf8')).length !== documents.length) {
    throw new Error('The backup could not be verified: refusing to continue.');
  }
  return file;
}

// ---------------------------------------------------------------- run

function printCounts(log, counts) {
  if (!Object.keys(counts).length) log('  none');
  for (const [key, byStatus] of Object.entries(counts).sort()) {
    const parts = Object.entries(byStatus).map(([status, n]) => `${status} ${n}`);
    log(`  ${key.padEnd(28)} ${parts.join(', ')}`);
  }
}

const total = (counts, status) => Object.values(counts).reduce((sum, byStatus) => sum + (byStatus[status] ?? 0), 0);

function printPlan(log, source, plan) {
  const publicObjects = [...source.values()].filter((object) => object.isPublic).length;
  const bytes = [...source.values()].reduce((sum, object) => sum + Number(object.size), 0);
  log(`  in source          ${source.size} (${bytes} bytes, ${publicObjects} public by ACL)`);
  log(`  to copy            ${plan.copy.length}`);
  log(`  to make public     ${plan.publish.length}`);
  log(`  identical          ${plan.identical.length}`);
  log(`  conflicts          ${plan.conflicts.length}`);
  log(`  only in target     ${plan.onlyInTarget}`);
}

/**
 * The whole tool. Dry run unless `apply`. Returns the process exit code.
 * `from` and `to` are Admin SDK buckets. Swap them to reverse a move.
 */
export async function run({ db, from, to, copy, rewrite, apply, verify, backupDir }, log = console.log) {
  if (from.name === to.name) throw new Error('--from and --to are the same bucket.');
  if (apply && verify) throw new Error('Use either --apply or --verify.');
  if (apply && !copy && !rewrite) throw new Error('--apply needs --copy, --rewrite or both.');
  if (apply && !backupDir) throw new Error('--apply needs --backup-dir.');
  if (apply) assertOutsideRepo(backupDir);
  const both = !copy && !rewrite;
  const doCopy = copy || both || verify;
  const doRewrite = rewrite || both || verify;

  const source = await listObjects(from);
  if (!source) throw new Error('The --from bucket does not exist.');
  let target = await listObjects(to);
  if (!target) {
    if (apply || verify) throw new Error('The --to bucket does not exist.');
    log('The --to bucket does not exist yet.\n');
    target = new Map();
  }

  if (apply) {
    const documents = await readDatabase(db);
    writeBackup(backupDir, documents);
    log(`Backup written and verified: ${documents.length} documents.\n`);
  }

  let failed = false;
  if (doCopy) {
    let plan = planCopy(source, target);
    log('Objects:');
    printPlan(log, source, plan);
    if (apply) {
      await copyObjects(from, to, source, plan);
      // Verify against a fresh listing: count, size, checksums, metadata and public access.
      target = await listObjects(to);
      plan = planCopy(source, target);
      log(`Copied. Verified ${plan.identical.length} of ${source.size} objects as identical in the target.`);
      failed ||= plan.identical.length !== source.size;
    }
    if (verify) failed ||= plan.identical.length !== source.size;
    failed ||= plan.conflicts.length > 0;
    log('');
  }

  if (doRewrite) {
    const statusOf = objectStatus(source, target);
    let documents = await readDatabase(db);
    let { counts, ready } = scanReferences(documents, from.name, to.name, statusOf);
    log('References to the --from bucket (ready = can be rewritten, pending = copy first):');
    printCounts(log, counts);
    if (apply) {
      const changed = await rewriteDocuments(db, ready, from.name, to.name, statusOf);
      documents = await readDatabase(db);
      ({ counts, ready } = scanReferences(documents, from.name, to.name, statusOf));
      log(`Rewrote ${changed} documents. References left:`);
      printCounts(log, counts);
    }
    if (apply || verify) failed ||= total(counts, 'ready') + total(counts, 'pending') > 0;
    if (total(counts, 'broken')) log('Note: "broken" references name an object that is in neither bucket; left as they are.');
    if (total(counts, 'unrecognised')) log('Note: "unrecognised" mentions of the bucket are not download URLs; left as they are.');
    log('');
  }

  if (!apply && !verify) log('Dry run only — nothing written. Re-run with --apply to write.');
  else log(failed ? 'NOT COMPLETE — see the counts above.' : 'OK');
  return failed ? 1 : 0;
}
