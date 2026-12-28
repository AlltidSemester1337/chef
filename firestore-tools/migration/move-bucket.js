#!/usr/bin/env node
// Storage bucket move CLI (CHE-97). Usage and runbook in firestore-tools/README.md.
import { parseArgs } from 'node:util';
import { applicationDefault, initializeApp } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';
import { getStorage } from 'firebase-admin/storage';
import { run } from './bucket-move.js';

const USAGE = `Usage: node migration/move-bucket.js --project <id> --from <bucket> --to <bucket>
  [--copy] [--rewrite] [--apply --backup-dir <folder outside the repo>] [--verify]`;

const { values: args } = parseArgs({
  options: {
    project: { type: 'string' },
    from: { type: 'string' },
    to: { type: 'string' },
    copy: { type: 'boolean', default: false },
    rewrite: { type: 'boolean', default: false },
    apply: { type: 'boolean', default: false },
    verify: { type: 'boolean', default: false },
    'backup-dir': { type: 'string' }
  }
});

if (!args.project || !args.from || !args.to) {
  console.error(USAGE);
  process.exit(2);
}

// Both emulators or neither: a half-emulated run would mix test data with production.
const firestoreEmulator = process.env.FIRESTORE_EMULATOR_HOST;
const storageEmulator = process.env.FIREBASE_STORAGE_EMULATOR_HOST;
if (Boolean(firestoreEmulator) !== Boolean(storageEmulator)) {
  console.error('Set both FIRESTORE_EMULATOR_HOST and FIREBASE_STORAGE_EMULATOR_HOST, or neither.');
  process.exit(2);
}

const app = initializeApp(
  firestoreEmulator ? { projectId: args.project } : { projectId: args.project, credential: applicationDefault() }
);

console.log(`Target: ${firestoreEmulator ? 'EMULATOR' : 'PRODUCTION'} project ${args.project}`);
console.log(`Move:   ${args.from} → ${args.to}`);
console.log(`Mode:   ${args.apply ? 'APPLY' : args.verify ? 'verify' : 'dry-run'}\n`);

try {
  process.exitCode = await run({
    db: getFirestore(app),
    from: getStorage(app).bucket(args.from),
    to: getStorage(app).bucket(args.to),
    copy: args.copy,
    rewrite: args.rewrite,
    apply: args.apply,
    verify: args.verify,
    backupDir: args['backup-dir']
  });
} catch (error) {
  // SDK messages can name documents and objects.
  const message = String(error.message)
    .replace(/https?:\/\/\S+/g, '<url>')
    .replace(/\S*(recipes|users|videos)(\/|%2F)\S*/gi, '<path>');
  console.error(`Failed (${error.code ?? error.name}): ${message}`);
  console.error('Safe to run again.');
  process.exitCode = 1;
}
