# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.
Read the `./.ai/` docs listed below before working in the area they cover.
No files in this directory are allowed to edit unless explicitly instructed in prompt.

- `.ai/firestore-schema.md` — Firestore data model (collections, Timestamp/ordering conventions, security semantics). Reference this whenever working with data models or Firebase persistence. The app moved from Realtime Database to Firestore in CHE-50.
- `.ai/database-schema.md` — legacy Firebase Realtime Database schema. The RTDB was emptied and closed on 2026-10-08 (CHE-50); only relevant when reading old RTDB backups with the migration tooling (`firestore-tools/`).
- `.ai/db-migrations.md` — legacy record of RTDB migrations; same scope as `database-schema.md`.

## Project Overview

Chef is a personal cooking assistant Android app (Kotlin/Jetpack Compose) that generates recipes with AI models, manages recipe collections, and provides user authentication through Firebase. All AI calls (text completions, recipe images, cooking resources) and text-to-speech go through chef-backend, which also traces the AI calls (Phoenix Arize) for model evaluation. The app never calls an AI model directly.

## Build & Test Commands

The project requires JDK 17 and Android SDK with platform 36. `local.properties` must set `chefBackendUrl`, the base URL of chef-backend (separate repo, FastAPI on Cloud Run), which proxies all AI calls (text, recipe images, cooking resources) and text-to-speech. A valid `google-services.json` is also required. The app holds no AI/TTS API keys and ships no system prompts or prompt templates.

```bash
# Build the main Chef app
./gradlew :vertexai:app:assembleDebug

# Build the Play upload bundle (signed when release* keys are in local.properties — see play-store/README.md)
./gradlew :vertexai:app:bundleRelease

# Run unit tests for the main app
./gradlew :vertexai:app:testDebugUnitTest

# Run a single test class
./gradlew :vertexai:app:testDebugUnitTest --tests "com.formulae.chef.feature.model.RecipeTest"

# Lint check (ktlint) — fails on violations, never modifies files (same as CI)
./gradlew ktlintCheck

# Auto-fix ktlint violations in place
./gradlew ktlintFormat

# Check for dependency updates (filters out non-stable and blocklisted)
./gradlew dependencyUpdates
```

## Database Schema Changes

**Before making any changes to the database schema or migrating data, a backup of the current database state MUST be created first.**

Backups contain user data and **must be stored outside the repository** (e.g. `~/chef-backups/` or `~/Downloads/`) — never in the working tree, not even in gitignored folders, so they can never end up in a commit or be packaged into the APK (see CHE-49). Always verify the backup is non-empty: shell redirection (`cmd > file`) creates the file even when the export command fails.

Firestore: `gcloud firestore export gs://<bucket>/<prefix> --project $PROJECT_ID` (needs a Cloud Storage bucket — ask before creating one, it incurs a small storage cost).

The Realtime Database is retired (emptied and closed with deny-all rules in CHE-50). Its final backups live in `~/chef-backups/` and must be kept.

**This step is mandatory — no schema changes may proceed without a confirmed backup.**

### Firestore tooling (`firestore-tools/`)

Node package with the security-rule tests (`firestore.rules` at the repo root) and the RTDB → Firestore migration script. See `firestore-tools/README.md`.

```bash
cd firestore-tools && npm install && npm test   # Firestore + Storage rule tests and migration tests in the emulators
```

Any change to `firestore.rules` must come with a rule test in `firestore-tools/test/rules.test.js`, and any change to `storage.rules` with one in `firestore-tools/test/storage.rules.test.js` (Storage emulator).

## Development Practices

Ask for explicit confirmation before deleting any GCP or Firebase resource (databases, buckets, keys, services).

Use pragmatic TDD: write unit tests for models, ViewModels, and business logic where tests add real value. Avoid overly complex or brittle tests — don't mock deeply nested Firebase/AI dependencies just for coverage. UI flows and Firebase integration are covered by E2E testing, not unit tests.

**Tests are mandatory alongside implementation.** For every new feature or change, tests covering the new logic must be included in the same session — never deferred. Specifically:
- New data model fields → add assertions to the existing model test class
- New state management methods (e.g. in `*UiState`) → add or extend a `*UiStateTest` class
- New ViewModel logic (where injectable/fakeable) → extend or create a `*ViewModelTest` with fake dependencies
- Skip tests only for code that has deep Firebase/AI constructor dependencies that cannot be injected (e.g. `ChatViewModel`, `SignInViewModel`)

## Architecture

Use abstractions such as service and UI layers to adhere to SRP and keep business logic cleanly separated from other responsibilities.

### Module Structure

The primary app is **`:vertexai:app`** — this is where all Chef-specific code lives.

### Main App (`vertexai/app/src/main/kotlin/com/formulae/chef/`)

**Entry point:** `MainActivity` — initializes Firebase and App Check, then launches Compose UI via `AppNavigation`.

**Navigation:** `AppNavigation` uses Jetpack Navigation Compose with 4 routes: `home`, `generate` (the chat), `collection` (optional `tab`/`recipeId` args, see `ChefRoutes`), `signIn`.

**Feature packages follow a vertical-slice pattern:**
- `feature/chat/` — `ChatViewModel` (AndroidViewModel) handles the chat, recipe derivation from chat messages (extracts JSON), preference detection and history compaction through chef-backend (one `AiPurpose` per use), and recipe images (`RecipeImageService`: the backend generates the image, uploads it to Storage and returns the download URL). `OverlayChatViewModel` and `AskChefVariantViewModel` also go through the backend.
- `feature/home/` — `HomeViewModel` fetches cooking resources from chef-backend (`CookingResourcesService`, sends only the locale; the backend reads the user's preferences) and caches them for 7 days in `users/{uid}.cooking_resources`.
- `feature/collection/` — `CollectionViewModel` (ViewModel) with injected `RecipeRepository`. Manages recipe list display and removal.
- `feature/useraccount/` — `SignInViewModel` handles Firebase email/password auth flow.
- `feature/model/` — `Recipe` (main data model with nested `Ingredient`, `Nutrient`, `Difficulty` enum) and `Recipes` wrapper.

**Services layer:**
- `services/authentication/` — `UserSessionService` interface with `UserSessionServiceFirebaseImpl` (Firebase Auth with `callbackFlow` for auth state).
- `services/persistence/` — repository interfaces with Firestore implementations (`RecipeRepositoryImpl`, `RecipeVariantRepositoryImpl`, `RecipeListRepositoryImpl`, `ChatHistoryRepositoryImpl`, `LikedMessagesRepositoryImpl`, `UserPreferencesRepositoryImpl`, `CookingResourcesRepositoryImpl`). `FirebaseInstance` holds the Firestore instance; `FirestorePaths` the collection/field names. Writes to the `users/{uid}` document must use `SetOptions.merge()`/`update()` — a plain `set()` would drop the server-owned `betaInteractionCount`, which the rules reject.
- `services/voice/` — `SpeechInputManager` (wraps Android `SpeechRecognizer`), TTS via `ChefBackendClient` (`TextToSpeechService`, MP3 from the backend), `AudioPlayer` (in-memory MP3 via `MediaPlayer`). All three are instantiated at the composable layer via `rememberVoiceController()` in `feature/chat/ui/VoiceController.kt`.

**ViewModel creation:** Factory pattern, one `*ViewModelFactory` per ViewModel in the root package (e.g. `GenerativeViewModelFactory`, `CollectionViewModelFactory`, `SignInViewModelFactory`). Assets are shipped verbatim in the APK, so `src/main/assets/` must stay empty (enforced by the `verifyAssets` Gradle task) — never credentials, prompts or DB exports.

### Key Design Decisions

- `Recipe.copyOf()` is a custom copy method (not the data class `copy()`) because Firebase deserialization requires mutable `var` fields with `@PropertyName` annotations that don't work correctly with Kotlin's generated `copy()`.
- Domain models keep timestamps as ISO-8601 `String`s; Firestore stores them as `Timestamp`. Each model has an `@Exclude`d string field plus a `…Timestamp` accessor annotated `@PropertyName("<field>")` that converts via `FirestoreTime`. Firestore auto-IDs are random, so ordering always comes from a timestamp field, never from document IDs. Orphaned recipes have the `uid` field absent (not `null`) because `Recipe.uid` is non-null.
- Classes that Firestore or Gson (de)serialize by reflection must live in `feature/model/` (kept wholesale by `proguard-rules.pro`) or be annotated `@Keep`; otherwise R8 strips them and only the release build breaks. `verifyReleaseModelsKept` (runs after `minifyReleaseWithR8`, also in CI) checks the sources and `mapping.txt`.
- Chat history uses the app's own `Content`/`Part` data classes (`services/persistence/ChatHistoryRepository.kt`) for both Firestore serialization and backend requests.
- Text generation goes through chef-backend (`services/backend/ChefBackendClient`, `POST /v1/ai/complete`) with an `AiPurpose`; the backend picks system prompt, model and parameters, enforces the beta quota (429 → quota dialog, 403 → email verification dialog) and traces the calls. Requests carry the Firebase ID token and App Check token. ViewModels depend on the `AiCompletionService` interface, so they can be unit tested with a fake. Recipe images (`POST /v1/images/recipe`, daily per-user budget → 429 `rate_limited`) and cooking resources (`POST /v1/cooking-resources`) use the same client, headers and error mapping, behind `RecipeImageService` and `CookingResourcesService`. The app has no Firebase AI Logic (`firebase-vertexai`) or Firebase Storage dependency.
- Voice I/O (mic input, TTS playback) is wired at the composable layer, not the ViewModel layer — `OverlayChatViewModel` has no Application context, and audio I/O is transient UI state. The shared `rememberVoiceController()` composable in `VoiceController.kt` encapsulates all voice lifecycle management for both chat interfaces.

## ADB Device Interaction

**Do not use ADB tools proactively.** Only use ADB (screenshots, taps, logcat, install, etc.) when the user explicitly asks for it — manual device driving is faster than automation for most verification steps, including ones that seem simple. Default to asking the user to check the device/app and report back.

App package name: `com.formulae.chef`

Useful ADB commands for this project (for use once ADB use has been requested):

```bash
# Check connected devices
adb devices

# Take a screenshot (saves locally)
adb exec-out screencap -p > /tmp/chef-screen.png

# Stream logcat filtered to the app (live)
adb logcat -v time | grep "com\.formulae\.chef"

# Collect recent logs (last 200 lines, app + errors/warnings)
adb logcat -d -v time | grep -E "com\.formulae\.chef|E/|W/" | tail -200

# Check crash buffer
adb logcat -d -b crash | tail -100

# Clear logcat buffer
adb logcat -c

# Check if app process is running
adb shell pidof com.formulae.chef

# Dump UI hierarchy (for layout inspection)
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml /tmp/chef-ui.xml

# Start the app
adb shell am start -n com.formulae.chef/.MainActivity

# Force-stop the app
adb shell am force-stop com.formulae.chef

# Clear app data
adb shell pm clear com.formulae.chef

# Install a debug build
adb install -r vertexai/app/build/outputs/apk/debug/app-debug.apk
```

Use `/adb-troubleshoot` to run a guided troubleshooting session against the connected device.

## Integration Tests

Integration tests for the Firestore repositories live in `vertexai/app/src/androidTest/.../persistence/`. They run against the **Firestore + Auth emulators with the production `firestore.rules`**, signing in as fresh anonymous users (see `FirestoreEmulator.kt`).

### Setup

```bash
# Firebase CLI is a local devDependency of firestore-tools/ (Node 18 compatible)
cd firestore-tools && npm install

# Use the project_id from google-services.json — the emulators reject other project IDs (nothing reaches production)
npx firebase emulators:start --only firestore,auth --project $PROJECT_ID
```

Default emulator ports: `8080` (Firestore), `9099` (Authentication). Tests reach the host via `10.0.2.2`, so they need an Android **emulator** (not a physical device).

### Running

```bash
# Requires a connected Android device or running Android emulator
./gradlew :vertexai:app:connectedAndroidTest
```

### External REST API Integration Tests

This split matters — do not conflate the two categories:

- **Deterministic/cheap utility REST APIs** (e.g. chef-backend's auth/error handling — see `ChefBackendClientTest`): add an `androidTest` integration test that calls the real API. Guard the test with `assumeTrue(BuildConfig.<key>.isNotBlank())` so it is skipped automatically when the key is not configured (CI / reviewer machines). See `ChefBackendClientTest` for the pattern. These tests require a connected device/emulator and the relevant API key in `local.properties`. They are NOT run as part of normal unit tests — run with `./gradlew :vertexai:app:connectedAndroidTest`.
- **AI generation calls** (chef-backend's `/v1/ai/complete`, `/v1/images/recipe`, `/v1/cooking-resources`, or any other per-request-metered generative inference call): do **NOT** write an automated `androidTest` that hits the real API, even guarded — these cost money per token/request and have non-deterministic output. Unit-test only the pure request/response-shaping logic (e.g. request-body builders, response parsers) with hardcoded fixtures, no network. Regression testing for these is covered by manual E2E sessions, not automated integration tests.

## Context Hub (chub)

`chub` is a CLI for searching and retrieving LLM-optimized docs and skills. Use `/chub` to look up external API docs or skills relevant to the current task.

Contributors can install to enable the chub skill:

```bash
npm install -g @aisuite/chub
chub update   # download the registry
```

### Dependency Version Management

Plugin versions are declared directly in `build.gradle.kts`. Library versions for the main app are hardcoded in `vertexai/app/build.gradle.kts`. The root `build.gradle.kts` configures the `ben-manes.versions` plugin to reject non-stable candidates (except Firebase) and blocklisted dependencies.
