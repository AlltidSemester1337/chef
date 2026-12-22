# Review instructions

How to review changes in this repository. Project context, architecture and conventions are in `CLAUDE.md`; the data model is in `.ai/firestore-schema.md`.

Write all findings and summaries in English.

## Severity

**Important** is for problems worth blocking a merge: broken behaviour, crashes, data loss or leaks, security holes, avoidable running cost, and violations of the "Always check" rules below.

**Nit** is for everything else worth mentioning: naming, small refactorings, comments. Style is never more than a nit.

Judge against what this app is: a solo project in a small beta. Don't ask for enterprise-scale abstractions, resilience or configurability.

## Always check

### Security and secrets

- No API keys, tokens, service-account files, keystores, system prompts, prompt templates or database exports in the repository or the app. `src/*/assets/` stays empty.
- Changes to `firestore.rules` or `storage.rules` come with a test in `firestore-tools/test/` (`rules.test.js` or `storage.rules.test.js`), including a case that must be denied.
- Rules don't widen access by accident: only the owner (`uid`) writes a recipe and its variants, `users/{uid}` is private to that user, and server-owned data (`betaInteractionCount`, `videoUrl`, `recipe_of_the_month`, `video_generation_history`) stays read-only for clients.
- New fields the app writes to `recipes`, `variants` or `users/{uid}` are also allowed and validated in the rules. Otherwise the write is rejected in production.
- Requests to chef-backend carry both the Firebase ID token and the App Check token. Neither these tokens nor user content is logged.
- Client-side checks (quota, input length, ownership) are UX, not protection. The rules or the backend must enforce them too. If that depends on chef-backend, which is a separate repo, say what needs confirming there instead of assuming it is missing.

### Tests and architecture

- New logic has tests in the same PR: model fields, `*UiState` methods, ViewModel logic, parsers and formatters. A bug fix in testable logic has a regression test. The exceptions in `CLAUDE.md` apply, so don't ask for tests of code with Firebase/AI dependencies that can't be injected, or of pure spacing and colour changes.
- No automated test calls a real AI generation endpoint (`/v1/ai/complete`, `/v1/images/recipe`, `/v1/cooking-resources`).
- The app never calls an AI model directly. All AI and text-to-speech goes through chef-backend, and text completions name an `AiPurpose`.
- ViewModels depend on service and repository interfaces, not on Firebase or HTTP classes. Business logic doesn't live in composables. Audio I/O stays in the composable layer (`VoiceController.kt`).

### UI, UX and cost

The app is a reference case in a UX portfolio, so visible defects matter.

- Colours, type and shapes come from `ui/theme/`, not hardcoded values.
- Back, close and bottom-bar navigation return to where the user came from, and state doesn't leak between tabs or after sign-out.
- No dead controls: a button without a working handler on a given screen is hidden there. Actions only the owner may perform are hidden for others.
- Loading, empty and error states are handled, including the quota (429) and email verification (403) dialogs for AI calls.
- Icon-only controls have a `contentDescription`, and layouts survive long titles, large font sizes and small screens.
- No unnecessary Firestore reads or AI calls: watch for calls triggered by recomposition, repeated on every screen visit, made in a loop, or retried without a limit. Cooking resources keep their 7-day cache.
- New paid Google Cloud or Firebase usage is called out with its expected cost. The target for total running cost is under 50–100 SEK per month.

## Evidence

- Point to the `file:line` that shows the problem and describe a concrete scenario: what the user does or what the data looks like, and what goes wrong. Don't infer behaviour from names.
- Before reporting something as missing (a test, a rule, a handler), search for it.
- If you can't verify a suspicion from this repository, phrase it as a question.

## Nits

Report at most five nits per review, the most useful ones first. If there are more, give only the number of remaining nits in the summary.

## Skip

- Anything CI already enforces (`.github/workflows/pr-checks.yml`): ktlint formatting, compile errors, failing unit tests, and model classes stripped by R8.
- Generated and vendored files: `package-lock.json`, Gradle wrappers, `.kotlin/`.
- Legacy Realtime Database material (`database.rules.json`, `.ai/database-schema.md`, `.ai/db-migrations.md`), unless the PR changes it.
