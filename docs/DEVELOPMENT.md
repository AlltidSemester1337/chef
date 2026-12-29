# Developer guide

How to build, test and release the Chef Android app. For the project overview, see the [README](../README.md). Architecture notes for contributors (and for Claude Code) are in [`CLAUDE.md`](../CLAUDE.md) and [`.ai/`](../.ai/).

## Prerequisites

- JDK 17. If your system default differs, prefix Gradle commands with `JAVA_HOME=/path/to/jdk-17`.
- Android SDK with platform 36.
- A running [chef-backend](https://github.com/AlltidSemester1337/chef-backend). All AI calls and text-to-speech go through it.
- Node.js 18+ for the Firestore tooling and emulator tests.

## Required local files

These files are **gitignored** and must be obtained from the maintainer before building:

| File | Purpose |
|------|---------|
| `local.properties` | Must contain `chefBackendUrl`: the base URL of chef-backend, which serves AI text completions, recipe images, cooking resources and text-to-speech (the app holds no AI or TTS API keys). Optional: `chefWebUrl`, the base URL of the web pages that show recipes; when set, a community recipe is shared as a short text with a link instead of the whole recipe. Optional, for Play releases: `releaseStoreFile`, `releaseStorePassword`, `releaseKeyAlias`, `releaseKeyPassword` (upload-key signing, see [Release build](#release-build)). |
| `vertexai/app/google-services.json` | Firebase project configuration. For builds that don't talk to Firebase (like CI), copy `mock-google-services.json` instead. |

> **Never put credentials or data exports in `src/*/assets/`.** Assets are shipped verbatim in the APK/AAB and anyone with the app can read them. The `verifyAssets` task (runs before every build) fails if anything is there. The app ships no assets, and system prompts live on the backend. DB exports belong outside the repository entirely (e.g. `~/chef-backups/`).

## Build

```bash
./gradlew :vertexai:app:assembleDebug
```

Install on a connected device:

```bash
adb install -r vertexai/app/build/outputs/apk/debug/app-debug.apk
```

## Tests and checks

These run in CI on every pull request (`.github/workflows/pr-checks.yml`):

```bash
./gradlew ktlintCheck
```

```bash
./gradlew :vertexai:app:testDebugUnitTest
```

```bash
./gradlew :vertexai:app:minifyReleaseWithR8
```

The R8 step runs `verifyReleaseModelsKept`, which fails if a class that Firestore or Gson (de)serializes by reflection was stripped.

Auto-fix lint violations with `./gradlew ktlintFormat`.

### Firestore and Storage rules

Rule tests and the RTDB → Firestore migration tests run in the Firebase emulators:

```bash
cd firestore-tools && npm install && npm test
```

Any change to `firestore.rules` or `storage.rules` must come with a test in `firestore-tools/test/`. See [`firestore-tools/README.md`](../firestore-tools/README.md).

### Repository integration tests

The Firestore repository tests in `vertexai/app/src/androidTest/` run against the Firestore and Auth emulators with the production rules. They need an Android **emulator** (they reach the host via `10.0.2.2`):

```bash
cd firestore-tools && npx firebase emulators:start --only firestore,auth --project <project_id from google-services.json>
```

```bash
./gradlew :vertexai:app:connectedAndroidTest
```

AI model calls are never covered by automated tests (they cost money and are non-deterministic). Only request/response shaping is unit tested; the rest is manual E2E.

## Release build

Play releases are signed with an upload key (Play App Signing holds the app signing key). When the four `release*` keys are set in `local.properties`, `bundleRelease` signs the bundle. Without them, the bundle is left unsigned. See [`play-store/README.md`](../play-store/README.md) for the keytool command and the full Play Console checklist.

```bash
./gradlew :vertexai:app:bundleRelease
```

## Google Play

Store listing text, graphics and Data safety answers are in [`play-store/`](../play-store/). The [privacy policy](privacy-policy.md) and [account deletion](delete-account.md) pages are in `docs/`.

## Other components in this repo

| Path | What |
|---|---|
| `backend/rotw-job/` | Monthly Cloud Run Job that picks a Recipe of the Month and generates its video. See its [README](../backend/rotw-job/README.md). |
| `firestore-tools/` | Rule tests and the RTDB → Firestore migration script. |
| `firestore.rules`, `storage.rules` | Security rules, deployed with the Firebase CLI. |

## Contributing

Fork the repo or contact the maintainer at humlekottekonsult@gmail.com. Planned work is tracked in Linear.
