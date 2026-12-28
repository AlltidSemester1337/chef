# firestore-tools

Firestore and Storage security-rule tests (`../firestore.rules`, `../storage.rules`), the RTDB → Firestore migration script (CHE-50) and the Storage bucket move (CHE-97). Data model: `.ai/firestore-schema.md`.

```bash
cd firestore-tools
npm install
npm test            # rule, migration and bucket-move tests in the Firestore and Storage emulators (needs Java 11+)
npm run test:unit   # transform tests only, no emulator
```

`firebase-tools` is a local devDependency (pinned to 13.x for Node 18), so use `npx firebase …` from this folder.

## Migration

Input is an RTDB export (`firebase database:get /`). Output goes to Firestore via ADC — no key files:

```bash
gcloud auth application-default login
```

| Command | Effect |
|---|---|
| `npm run migrate -- --export <file> --project <id>` | Dry-run: per-collection counts + warnings, writes nothing |
| `… --apply` | Writes all documents (`set()` without merge, IDs = RTDB keys → safe to re-run, no duplicates) |
| `… --verify [--sample N \| --full]` | Compares counts per collection and deep-compares N random (default 25) or all documents |
| `… --apply --verify --full` | Typical cut-over run |

Set `FIRESTORE_EMULATOR_HOST=127.0.0.1:8080` to target a running emulator instead of production.

Notes:
- Every lossy step is reported as a warning (unknown nodes/fields, unparseable timestamps). Read them before `--apply`.
- Re-running never deletes: documents that exist only in Firestore are left alone and show up as count mismatches in `--verify`.
- Export files contain user data — keep them **outside the repo** (e.g. `~/Downloads/` or `~/chef-backups/`), never in the working tree, so they can't end up in a commit or the APK. Delete them after the cut-over.

## Moving images and videos to the EU bucket (CHE-97)

`migration/move-bucket.js` copies every object from one bucket to another and then replaces the bucket name in the download URLs stored in Firestore. It never deletes, never overwrites a different object and prints counts only.

| Flags | Effect |
|---|---|
| (none) | Dry run of both steps |
| `--apply --copy --backup-dir <folder>` | Back up the database, copy missing objects with their metadata and public access, verify count, size, checksums and metadata |
| `--apply --rewrite --backup-dir <folder>` | Back up, then rewrite URLs whose object is in the target. Other fields, `updatedAt` included, are not touched |
| `--verify` | Read-only: fails unless every object is in the target and no rewritable or pending reference remains |

The backup is a JSON file with every Firestore document (user data, mode 0600). The script refuses a folder inside a git working tree and writes nothing if the file cannot be read back. To reverse, swap `--from` and `--to`.

### Runbook

Before you start:

- **chef-backend must know both buckets**, so that account deletion cannot miss an image. It needs `CHEF_STORAGE_LEGACY_BUCKET` (the *other* bucket): a URL in either bucket counts as ours, and deletion removes the object from both. Deploy that change first. Without it, run steps 6–9 in one sitting: an account deleted between steps 7 and 9 can leave its images in the new bucket.
- Merge the PR, then run everything from the repository root in one shell.

```bash
(cd firestore-tools && npm ci)
gcloud auth application-default login
```

```bash
export PROJECT_ID=your-project-id
export OLD_BUCKET=$PROJECT_ID.firebasestorage.app
export NEW_BUCKET=chef-recipe-media-eu   # must match firestore.rules and ../firebase.storage-eu.json
export REGION=europe-north2
export BACKEND_SA=your-backend-service-account-email
export BACKUP_DIR=$HOME/chef-backups
move() { node firestore-tools/migration/move-bucket.js --project "$PROJECT_ID" --from "$OLD_BUCKET" --to "$NEW_BUCKET" "$@"; }
```

**1. Create the bucket** with per-object ACLs, like the old one: public `storage.googleapis.com` URLs and `rotw-job` depend on them.

```bash
gcloud storage buckets create "gs://$NEW_BUCKET" --project "$PROJECT_ID" --location "$REGION" --default-storage-class STANDARD --no-uniform-bucket-level-access --no-public-access-prevention --soft-delete-duration 7d
```

Check: `gcloud storage buckets describe "gs://$NEW_BUCKET"` shows `EUROPE-NORTH2` and `uniform_bucket_level_access: false`. The old bucket has no CORS, lifecycle or versioning settings to carry over.

**If the name is taken, stop here.** Bucket names are global, and this one is public in this repository. Choose another name and change it in `firestore.rules`, `../firebase.storage-eu.json`, the tests and this runbook before anything is deployed: the rules must never accept URLs in a bucket that is not yours.

**2. Firestore rules** (accept both buckets; nothing changes for users)

```bash
firestore-tools/node_modules/.bin/firebase deploy --only firestore:rules --project "$PROJECT_ID"
```

Check: the deploy succeeds and saving a recipe in the app still works.

**3. Link it to Firebase**, so that `firebasestorage.googleapis.com` URLs and Storage rules apply ([API](https://firebase.google.com/docs/reference/rest/storage/rest/v1beta/projects.buckets/addFirebase)).

```bash
curl -sS -X POST -H "Authorization: Bearer $(gcloud auth print-access-token)" -H "x-goog-user-project: $PROJECT_ID" -H "Content-Length: 0" "https://firebasestorage.googleapis.com/v1beta/projects/$(gcloud projects describe "$PROJECT_ID" --format="value(projectNumber)")/buckets/${NEW_BUCKET}:addFirebase"
```

Check: the reply names the bucket, and it is listed in the Firebase console under Storage.

**4. Storage rules** for the new bucket. Until then every `firebasestorage.googleapis.com` request to it is denied.

```bash
firestore-tools/node_modules/.bin/firebase deploy --only storage --config firebase.storage-eu.json --project "$PROJECT_ID"
```

Check: the console shows the rules of `storage.rules` for the new bucket.

**5. Access for the backend**: the same two roles it has on the old bucket.

```bash
gcloud storage buckets add-iam-policy-binding "gs://$NEW_BUCKET" --member "serviceAccount:$BACKEND_SA" --role roles/storage.objectCreator
gcloud storage buckets add-iam-policy-binding "gs://$NEW_BUCKET" --member "serviceAccount:$BACKEND_SA" --role "projects/$PROJECT_ID/roles/chefImageDeleter"
```

```bash
gcloud run services update chef-backend --project "$PROJECT_ID" --region "$REGION" --update-env-vars "CHEF_STORAGE_LEGACY_BUCKET=$NEW_BUCKET"
```

The second command makes account deletions from now on remove copies too. If `rotw-job` is deployed, its service account also needs `roles/storage.objectAdmin` on the new bucket.

**6. First copy**

```bash
move
```

```bash
move --apply --copy --backup-dir "$BACKUP_DIR"
```

Check: `Verified N of N objects`, `conflicts 0`, `OK`. Then both URL forms must answer `200` without sign-in. The video is public by ACL:

```bash
NAME=$(gcloud storage ls "gs://$NEW_BUCKET/videos/**" | head -1 | sed "s#gs://$NEW_BUCKET/##")
curl -s -o /dev/null -w '%{http_code}\n' "https://storage.googleapis.com/$NEW_BUCKET/$NAME"
curl -s -o /dev/null -w '%{http_code}\n' "https://firebasestorage.googleapis.com/v0/b/$NEW_BUCKET/o/${NAME//\//%2F}?alt=media"
```

**7. Switch the backend** (and `rotw-job`'s `FIREBASE_STORAGE_BUCKET`, if it is deployed)

First check that nothing was deleted from the old bucket since step 6: `only in target` must be `0` in this dry run. Anything else must be removed from the new bucket by hand.

```bash
move --copy
```

```bash
gcloud run services update chef-backend --project "$PROJECT_ID" --region "$REGION" --update-env-vars "CHEF_STORAGE_BUCKET=$NEW_BUCKET,CHEF_STORAGE_LEGACY_BUCKET=$OLD_BUCKET"
```

Check: generate a recipe in the app; its image shows, and the stored `imageUrl` names the new bucket.

**8. Second copy**, for images created between steps 6 and 7

```bash
move --apply --copy --backup-dir "$BACKUP_DIR"
```

Check: `OK`. `only in target` counts what was uploaded after the switch.

**9. Rewrite**

```bash
move --rewrite
```

```bash
move --apply --rewrite --backup-dir "$BACKUP_DIR"
```

```bash
move --verify
```

Check: `OK`. `broken` references name an object that was already missing. In the app: Home, Community, a recipe with its video, and recipe of the month. A recipe that showed no image before still shows none.

**10. A few days later**, run `move --verify` again. An app that had a recipe open during the rewrite can save the old URL back; if `ready` or `pending` references show up, repeat steps 8 and 9.

### Going back

- **Before step 7:** nothing uses the new bucket. Leave it.
- **After step 7:** point the backend (and `rotw-job`) at the old bucket again, copy what was uploaded meanwhile, and rewrite back. The rules accept both buckets throughout.

```bash
gcloud run services update chef-backend --project "$PROJECT_ID" --region "$REGION" --update-env-vars "CHEF_STORAGE_BUCKET=$OLD_BUCKET,CHEF_STORAGE_LEGACY_BUCKET=$NEW_BUCKET"
```

```bash
node firestore-tools/migration/move-bucket.js --project "$PROJECT_ID" --from "$NEW_BUCKET" --to "$OLD_BUCKET" --apply --copy --rewrite --backup-dir "$BACKUP_DIR"
```

### Later, as a separate step

Removing the old bucket and dropping it from `firestore.rules` is **not** part of this runbook and needs the owner's explicit approval. It is Firebase's default bucket, so `../firebase.json` and the docs that name it must be changed at the same time. Until then the old bucket is the fallback, and the data is still stored in the US.
