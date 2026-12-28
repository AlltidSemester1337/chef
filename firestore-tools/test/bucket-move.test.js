// Bucket move (CHE-97): pure logic, then end to end against the Firestore and Storage emulators.
// Own project and bucket names so it never clashes with the rule tests running in parallel.
import assert from 'node:assert/strict';
import { mkdtempSync, readdirSync, readFileSync, rmSync, statSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { initializeApp } from 'firebase-admin/app';
import { getFirestore, Timestamp } from 'firebase-admin/firestore';
import { getStorage } from 'firebase-admin/storage';
import {
  assertOutsideRepo,
  copyObjects,
  listObjects,
  planCopy,
  readDatabase,
  rewriteDocuments,
  rewriteText,
  run,
  writeBackup
} from '../migration/bucket-move.js';

const OLD = 'demo-move-old';
const NEW = 'demo-move-new';
const firebaseUrl = (bucket, name) =>
  `https://firebasestorage.googleapis.com/v0/b/${bucket}/o/${encodeURIComponent(name)}?alt=media`;
const gcsUrl = (bucket, name) => `https://storage.googleapis.com/${bucket}/${name}`;

describe('rewriteText', () => {
  const ready = () => 'ready';

  it('replaces only the bucket, in both URL forms, keeping the query', () => {
    const tokenUrl = `${firebaseUrl(OLD, 'recipes/a.jpg')}&token=abc`;
    assert.equal(rewriteText(tokenUrl, OLD, NEW, ready), `${firebaseUrl(NEW, 'recipes/a.jpg')}&token=abc`);
    assert.equal(rewriteText(gcsUrl(OLD, 'recipes/1/s.jpg'), OLD, NEW, ready), gcsUrl(NEW, 'recipes/1/s.jpg'));
  });

  it('looks up the decoded object name, without trailing punctuation', () => {
    const names = [];
    const text = `Bild: ${gcsUrl(OLD, 'recipes/a.jpg')}. Och (${firebaseUrl(OLD, 'recipes/b c.jpg')})`;
    const out = rewriteText(text, OLD, NEW, (name) => (names.push(name), 'ready'));
    assert.deepEqual(names, ['recipes/a.jpg', 'recipes/b c.jpg']);
    assert.equal(out, text.replaceAll(OLD, NEW));
  });

  it('leaves foreign URLs, look-alike buckets and missing objects alone', () => {
    for (const text of [
      'https://example.com/recipes/a.jpg',
      gcsUrl('another-bucket', 'recipes/a.jpg'),
      gcsUrl(`${OLD}-x`, 'recipes/a.jpg'),
      `https://example.com/?u=${OLD}`
    ]) {
      assert.equal(rewriteText(text, OLD, NEW, ready), text);
    }
    for (const status of ['pending', 'broken']) {
      assert.equal(rewriteText(gcsUrl(OLD, 'recipes/a.jpg'), OLD, NEW, () => status), gcsUrl(OLD, 'recipes/a.jpg'));
    }
  });

  it('reports other ways of naming the bucket', () => {
    const seen = [];
    rewriteText(`gs://${OLD}/recipes/a.jpg`, OLD, NEW, ready, (status) => seen.push(status));
    assert.deepEqual(seen, ['unrecognised']);
  });
});

// The Storage emulator ignores ACLs, so public access is tested against a fake bucket.
describe('copy and public access', () => {
  const object = (extra) => ({
    generation: '1', size: '3', crc32c: 'c', md5Hash: 'm', contentType: 'image/jpeg', custom: {}, isPublic: false,
    ...extra
  });

  function fakeBucket(calls) {
    return {
      file: (name) => ({
        name,
        copy: async (destination, options) => calls.push(['copy', destination.name, options.preconditionOpts]),
        acl: { add: async (entry) => calls.push(['acl', name, entry.entity, entry.role]) }
      })
    };
  }

  it('makes exactly the public objects public, and repairs a copy that is not', async () => {
    const source = new Map([['pub', object({ isPublic: true })], ['private', object()], ['half', object({ isPublic: true })]]);
    const target = new Map([['half', object()]]);
    const plan = planCopy(source, target);
    assert.deepEqual([plan.copy, plan.publish], [['pub', 'private'], ['half']]);

    const calls = [];
    await copyObjects(fakeBucket(calls), fakeBucket(calls), source, plan);
    assert.deepEqual(calls, [
      ['copy', 'pub', { ifGenerationMatch: 0 }],
      ['acl', 'pub', 'allUsers', 'READER'],
      ['copy', 'private', { ifGenerationMatch: 0 }],
      ['acl', 'half', 'allUsers', 'READER']
    ]);
  });

  it('reports a different object as a conflict, never as a copy', () => {
    const source = new Map([['a', object()], ['b', object()], ['c', object()], ['d', object()]]);
    const target = new Map([
      ['a', object({ crc32c: 'other' })],
      ['b', object({ cacheControl: 'no-cache' })],
      ['c', object({ custom: { firebaseStorageDownloadTokens: 'added-later' } })],
      ['d', object()],
      ['e', object()]
    ]);
    const plan = planCopy(source, target);
    assert.deepEqual(plan.conflicts, ['a', 'b']);
    assert.deepEqual(plan.identical, ['c', 'd']);
    assert.deepEqual([plan.copy, plan.onlyInTarget], [[], 1]);
  });
});

describe('backup', () => {
  let dir;
  before(() => (dir = mkdtempSync(join(tmpdir(), 'move-bucket-test-'))));
  after(() => rmSync(dir, { recursive: true, force: true }));

  it('refuses a folder inside the repository, also one that does not exist yet', () => {
    const repo = fileURLToPath(new URL('..', import.meta.url));
    assert.throws(() => assertOutsideRepo(repo), /git working tree/);
    assert.throws(() => assertOutsideRepo(join(repo, 'db-backups', 'new')), /git working tree/);
    assert.doesNotThrow(() => assertOutsideRepo(join(dir, 'new')));
  });

  it('refuses an empty database', () => assert.throws(() => writeBackup(dir, []), /no documents/));

  it('writes an owner-only file that keeps Timestamps apart from text', () => {
    const file = writeBackup(dir, [{ path: 'a/b', data: { at: new Timestamp(1, 2), list: [{ x: 'y' }] } }]);
    assert.equal(statSync(file).mode & 0o777, 0o600);
    assert.deepEqual(JSON.parse(readFileSync(file, 'utf8')), [
      { path: 'a/b', data: { at: { __type: 'timestamp', seconds: 1, nanoseconds: 2 }, list: [{ x: 'y' }] } }
    ]);
  });
});

const emulators = process.env.FIRESTORE_EMULATOR_HOST && process.env.FIREBASE_STORAGE_EMULATOR_HOST;

describe('bucket move against the emulators', { skip: !emulators && 'emulators not running' }, () => {
  const PROJECT = 'demo-chef-move';
  const PHOTO = 'recipes/0b7d8a3e-5c1f-4e2a-9d6b-1f2e3d4c5b6a.jpg';
  const LEGACY = 'recipes/1739388695424/sample_0.jpg';
  const VIDEO = 'videos/rotw/2026-09-secretid.mp4';
  const updatedAt = new Timestamp(1_700_000_000, 123_456_000);
  let db;
  let from;
  let to;
  let backupDir;
  let output = [];

  const recipe = (imageUrl) => ({ title: 'Hemlig soppa', imageUrl, updatedAt, tags: ['soppa'] });
  const move = (options, direction = [from, to]) =>
    run({ db, from: direction[0], to: direction[1], backupDir, ...options }, (line) => output.push(line));
  const dump = async () =>
    Object.fromEntries((await readDatabase(db)).map(({ path, data }) => [path, data]));
  const names = async (bucket) => [...(await listObjects(bucket)).keys()].sort();

  async function wipe() {
    await fetch(`http://${process.env.FIRESTORE_EMULATOR_HOST}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, {
      method: 'DELETE'
    });
    for (const bucket of [from, to]) await bucket.deleteFiles();
  }

  let original;

  before(async () => {
    const app = initializeApp({ projectId: PROJECT }, 'bucket-move-test');
    db = getFirestore(app);
    from = getStorage(app).bucket(OLD);
    to = getStorage(app).bucket(NEW);
    backupDir = mkdtempSync(join(tmpdir(), 'move-bucket-test-'));
    await wipe();

    await from.file(PHOTO).save(Buffer.from('photo'), {
      resumable: false,
      metadata: {
        contentType: 'image/jpeg',
        cacheControl: 'no-cache',
        contentDisposition: "inline; filename*=utf-8''a.jpg",
        metadata: { firebaseStorageDownloadTokens: 'token-1', note: 'kept' }
      }
    });
    await from.file(LEGACY).save(Buffer.from('legacy'), { resumable: false, contentType: 'image/jpeg' });
    await from.file(VIDEO).save(Buffer.from('video'), { resumable: false, contentType: 'video/mp4' });

    await db.doc('recipes/firebase-form').set(recipe(firebaseUrl(OLD, PHOTO)));
    await db.doc('recipes/gcs-form').set({ ...recipe(gcsUrl(OLD, LEGACY)), videoUrl: gcsUrl(OLD, VIDEO) });
    await db.doc('recipes/foreign').set(recipe('https://example.com/a.jpg'));
    await db.doc('recipes/missing').set(recipe(gcsUrl(OLD, 'recipes/gone.jpg')));
    await db.doc('recipe_of_the_month/m1').set({ videoUrl: gcsUrl(OLD, VIDEO), createdAt: updatedAt });
    // No users/u1 document: subcollections of a missing parent must still be found.
    await db.doc('users/u1/chat_history/c1').set({
      role: 'model',
      parts: [{ text: `Se ${firebaseUrl(OLD, PHOTO)} !` }],
      createdAt: updatedAt
    });
    await db.doc('account_image_deletions/r9').set({ uid: 'u9', imageUrl: gcsUrl(OLD, LEGACY) });
    original = await dump();
  });

  after(async () => {
    await wipe();
    rmSync(backupDir, { recursive: true, force: true });
  });

  it('writes nothing in a dry run', async () => {
    assert.equal(await move({}), 0);
    assert.deepEqual(await dump(), original);
    assert.deepEqual(await names(to), []);
    assert.deepEqual(readdirSync(backupDir), []);
  });

  it('refuses to apply without a backup folder, or with one inside the repository', async () => {
    await assert.rejects(move({ apply: true, copy: true, backupDir: undefined }), /--backup-dir/);
    await assert.rejects(move({ apply: true, copy: true, backupDir: fileURLToPath(new URL('.', import.meta.url)) }), /git/);
    assert.deepEqual(await names(to), []);
  });

  it('does not rewrite a reference before its object is in the target', async () => {
    assert.equal(await move({ apply: true, rewrite: true }), 1);
    assert.deepEqual(await dump(), original);
  });

  it('copies every object with its metadata and checksum', async () => {
    assert.equal(await move({ apply: true, copy: true }), 0);
    assert.deepEqual(await names(to), await names(from));
    const [source, target] = [await listObjects(from), await listObjects(to)];
    for (const [name, object] of source) {
      const { generation, ...expected } = object;
      const { generation: ignored, ...actual } = target.get(name);
      assert.deepEqual(actual, expected, name);
    }
    assert.equal(target.get(PHOTO).cacheControl, 'no-cache');
    assert.equal(target.get(PHOTO).custom.firebaseStorageDownloadTokens, 'token-1');
    assert.equal(target.get(PHOTO).custom.note, 'kept');
  });

  it('rewrites only the bucket, and can be run again', async () => {
    output = [];
    assert.equal(await move({ apply: true, copy: true, rewrite: true }), 0);
    const moved = await dump();
    const expected = structuredClone(original);
    assert.equal(moved['recipes/firebase-form'].imageUrl, firebaseUrl(NEW, PHOTO));
    assert.equal(moved['recipes/gcs-form'].imageUrl, gcsUrl(NEW, LEGACY));
    assert.equal(moved['recipes/gcs-form'].videoUrl, gcsUrl(NEW, VIDEO));
    assert.equal(moved['recipe_of_the_month/m1'].videoUrl, gcsUrl(NEW, VIDEO));
    assert.equal(moved['users/u1/chat_history/c1'].parts[0].text, `Se ${firebaseUrl(NEW, PHOTO)} !`);
    assert.equal(moved['account_image_deletions/r9'].imageUrl, gcsUrl(NEW, LEGACY));
    assert.equal(moved['recipes/foreign'].imageUrl, expected['recipes/foreign'].imageUrl);
    assert.equal(moved['recipes/missing'].imageUrl, gcsUrl(OLD, 'recipes/gone.jpg'));
    assert.ok(moved['recipes/firebase-form'].updatedAt.isEqual(updatedAt));
    assert.equal(moved['recipes/firebase-form'].title, 'Hemlig soppa');

    assert.equal(await move({ apply: true, copy: true, rewrite: true }), 0);
    assert.deepEqual(await dump(), moved);
    assert.equal(await move({ verify: true }), 0);
    assert.equal(readdirSync(backupDir).length, 4); // one per --apply
  });

  it('prints counts only', () => {
    const text = output.join('\n');
    assert.match(text, /recipes\s+ready 3, broken 1/);
    for (const secret of ['https://', 'Hemlig', 'firebase-form', 'u1/', 'secretid', PHOTO]) {
      assert.ok(!text.includes(secret), secret);
    }
  });

  it('can be reversed, including an image uploaded after the switch', async () => {
    const added = 'recipes/11111111-2222-3333-4444-555555555555.jpg';
    await to.file(added).save(Buffer.from('new'), { resumable: false, contentType: 'image/jpeg' });
    await db.doc('recipes/after-switch').set(recipe(firebaseUrl(NEW, added)));

    assert.equal(await move({ apply: true, copy: true, rewrite: true }, [to, from]), 0);
    const { 'recipes/after-switch': newRecipe, ...rest } = await dump();
    assert.deepEqual(rest, original);
    assert.equal(newRecipe.imageUrl, firebaseUrl(OLD, added));
  });

  it('builds on what a document holds when it is written, not when it was found', async () => {
    const path = 'recipes/firebase-form';
    const other = 'https://example.com/replaced.jpg';
    await db.doc(path).update({ imageUrl: other, title: 'Ändrad' });
    await db.doc('recipes/gcs-form').update({ title: 'Också ändrad' });
    const changed = await rewriteDocuments(db, [path, 'recipes/gcs-form', 'recipes/deleted'], OLD, NEW, () => 'ready');
    assert.equal(changed, 1);
    assert.equal((await db.doc(path).get()).get('imageUrl'), other);
    const gcs = (await db.doc('recipes/gcs-form').get()).data();
    assert.deepEqual([gcs.title, gcs.imageUrl], ['Också ändrad', gcsUrl(NEW, LEGACY)]);
    assert.ok(!(await db.doc('recipes/deleted').get()).exists);
  });

  it('never overwrites a different object in the target', async () => {
    await to.file(VIDEO).save(Buffer.from('something else'), { resumable: false, contentType: 'video/mp4' });
    assert.equal(await move({ apply: true, copy: true }), 1);
    const [kept] = await to.file(VIDEO).download();
    assert.equal(kept.toString(), 'something else');
  });
});
