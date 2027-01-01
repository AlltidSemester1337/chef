<p align="center">
  <img src="vertexai/app/src/main/res/mipmap-xxxhdpi/logo_round.webp" width="96" alt="Chef app icon">
</p>

<h1 align="center">Chef</h1>

<p align="center">
  <b>A collaborative, personal recipe book with an AI sous-chef.</b><br>
  Android app · Kotlin · Jetpack Compose · Firebase · Cloud Run · MCP
</p>

<p align="center">
  <a href="https://github.com/AlltidSemester1337/chef/actions/workflows/pr-checks.yml"><img src="https://github.com/AlltidSemester1337/chef/actions/workflows/pr-checks.yml/badge.svg?branch=main" alt="CI"></a>
</p>

<p align="center">
  <a href="docs/case-study.md"><b>Case study: decisions and lessons</b></a> ·
  <a href="https://www.youtube.com/watch?v=M8ywQQEteFQ">▶ Watch the 4.0 demo</a> ·
  <a href="https://www.youtube.com/playlist?list=PL3z3ETRVg-c4teb_hZ8OzLwx7ySJKoB1Q">All demos</a> ·
  <a href="docs/DEVELOPMENT.md">Developer guide</a>
</p>

---

## What it is

Chef is a recipe book that you build together with an AI, and that you can share with other cooks.
You chat (or talk) your way to a recipe, save it, adapt it, and come back to it when you cook.
The collection is the core of the product. AI is one way to fill it, and MCP is another:
the same recipe book can be read and extended from Claude or any other MCP client.

I do all the engineering and operations: Android app, backend, infrastructure, security and the
Google Play release. Amanda Enberg is the product designer. It is currently in open beta on Google Play (internal testing).

## Features

### Chat your way to a recipe

<img src="play-store/listings/en-US/images/phoneScreenshots/4_chat.png" align="right" width="170" alt="Chat with recipe cards">

- **Chat to a recipe.** Ask for "a quick vegetarian weeknight dinner" or "something with the leftover chicken". Chef answers with recipe cards that you can open, compare and save.
- **Chef on every screen.** A floating chat button answers questions about the recipe you are looking at.
- **Personal suggestions.** Chef learns your preferences (diet, favourite cuisines) and uses them in its answers.

<br clear="right">

### Complete recipes, made yours

<img src="play-store/listings/en-US/images/phoneScreenshots/2_recipe_detail.png" align="right" width="170" alt="Recipe detail">

- **Complete recipes.** Ingredients, step-by-step instructions, prep and cooking time, difficulty, servings, nutrition per serving and tips, plus an AI-generated photo.
- **Save from the community.** Bookmark someone else's recipe to get your own copy, which you can add to your lists and make variants of.
- **Make it yours.** Ask Chef to adjust a recipe (make it vegan, swap an ingredient) and save the result as a variant. Pin the variants you cook most.

<br clear="right">

### Cook from it

<img src="play-store/listings/en-US/images/phoneScreenshots/3_ingredients.png" align="right" width="170" alt="Ingredients tab with variants and read-aloud">

- **Adjust servings.** Scale the ingredient quantities to the number of servings you cook, on the Ingredients tab and in cooking mode.
- **Cooking mode.** A distraction-free view that shows one step at a time.
- **Hands-free voice.** Speak to Chef while you cook, and it reads recipes and answers back to you.

<br clear="right">

### Organise your collection

<img src="play-store/listings/en-US/images/phoneScreenshots/5_collections.png" align="right" width="170" alt="Collections">

- **Collections and lists.** Search and filter by tags (cuisine, main ingredient, cooking time) and group recipes into lists like "Work week" or "Dinner party".
- **Your book and the community's.** Your own recipes and the shared community collection, side by side.

<br clear="right">

### Share and discover

<img src="play-store/listings/en-US/images/phoneScreenshots/1_home.png" align="right" width="170" alt="Home screen">

- **Community recipes.** Favourites are shared with all users. Copy someone else's recipe into your own book and adapt it.
- **Display name.** Optionally choose a name that others see on the recipes you share. Email addresses are never shown.
- **Recipe of the Month.** A monthly featured recipe with a short AI-generated video.
- **Curated cooking resources.** The home screen suggests cooking resources picked for your preferences.

<br clear="right">

### Use it outside the app (MCP)

The recipe book is exposed as an [MCP](https://modelcontextprotocol.io) server by [chef-backend](https://github.com/AlltidSemester1337/chef-backend): `search_recipes`, `get_recipe`, `save_recipe`, `list_recipe_variants` and `save_recipe_variant`. Plan a week of dinners in Claude, and save the result straight into your Chef collection.

## Architecture

```mermaid
flowchart LR
    subgraph device["Device"]
        App["Android app<br/>Kotlin · Jetpack Compose"]
    end
    MCP["MCP clients<br/>(Claude, …)"]
    subgraph gcp["Google Cloud (europe-north2)"]
        Backend["chef-backend<br/>FastAPI on Cloud Run"]
        Job["rotw-job<br/>Cloud Run Job (monthly)"]
        FS[("Cloud Firestore")]
        ST[("Cloud Storage")]
    end
    LLM["AI models<br/>text · images · TTS"]
    Langfuse["Langfuse<br/>AI tracing"]

    App -- "Firebase Auth + App Check" --> FS
    App -- "ID token + App Check token" --> Backend
    MCP --> Backend
    Backend --> LLM
    Backend --> Langfuse
    Backend --> FS
    Backend --> ST
    Job -- "Veo video" --> ST
    Job --> FS
```

- **Thin client.** The app holds no AI or TTS keys and no prompts. Each AI request names a *purpose* (`chat`, `derive_recipe_json`, `recipe_adjust`, …). The backend picks the system prompt, model and parameters, enforces the beta quota and traces the call. This lets me switch models without an app release.
- **Firestore as the API for user data.** The app reads and writes recipes, lists and chat history directly. `firestore.rules` defines who may do what and validates document shape, and every rule has an emulator test.
- **Vertical-slice feature packages** (`chat`, `collection`, `home`, `useraccount`), with a service layer (`authentication`, `persistence`, `backend`, `voice`) behind interfaces, so ViewModels can be unit tested with fakes.

| Repository | Contents |
|---|---|
| **chef** (this repo) | Android app, Firestore and Storage rules with tests, migration tooling, `rotw-job`, Play Store assets |
| [chef-backend](https://github.com/AlltidSemester1337/chef-backend) | FastAPI service: AI proxy, recipe images, TTS, beta quota, MCP server |

## Engineering highlights

### Security and incident response
- **Nothing secret ships in the APK.** After an incident where credentials and a database export were packaged into a release build (CHE-49), I cleaned up the exposed credentials and added build guards: `verifyAssets` fails the build if anything is in `assets/`, and all AI traffic moved behind the backend.
- **Defence in depth.** Firebase App Check (Play Integrity) plus a Firebase ID token on every backend call. Server-owned fields such as the beta quota counter are rejected by the rules if a client writes them. Clients cannot write to Storage at all.
- **Rules as a tested API.** Firestore rules validate field sets, types and sizes for recipes and variants. Tests run against the emulators (`firestore-tools/test/`).
- **Release-only failures caught in CI.** `verifyReleaseModelsKept` runs after R8 and fails if a class that Firestore or Gson serialises by reflection was stripped.
- Findings from two security audits were turned into tracked issues and fixed one by one.

### Architecture and migrations
- **Realtime Database → Cloud Firestore** with no data loss: a backup first, a tested migration script (`firestore-tools/`), push-ID timestamps decoded into real `Timestamp` fields, then a cutover and retirement of the old database.
- **Deliberate infrastructure choices.** Firestore in `europe-north2` (Stockholm), chosen for latency and data residency for mostly Swedish users. Sized to stay within the free tier, with a documented path to realtime listeners if reads grow.
- **AI calls are observable.** The backend traces AI calls with OpenTelemetry to Langfuse, so latency, token use and errors can be compared between prompts and models. Users' messages and IDs are left out of the traces.
- **Provider-agnostic AI.** The app started on Gemini via Firebase AI Logic. Now it only talks to the backend proxy, which can route each purpose to any provider without an app release.

### AI-assisted development
Chef is built with [Claude Code](https://claude.com/claude-code) as a pair programmer, with a deliberate process around it:
- [`CLAUDE.md`](CLAUDE.md) and [`.ai/`](.ai/) hold the architecture, data model and team rules (tests are mandatory, backups before schema changes, no secrets in assets).
- Custom commands in [`.claude/commands/`](.claude/commands/) encode the workflows: `implement-feature` (Linear issue → worktree → PR), `fix-issue` and `adb-troubleshoot` (logs and screenshots from the device over ADB).
- Work is planned in Linear (`CHE-xx`), and every change goes through a PR with ktlint, build, unit tests and an R8 check in GitHub Actions.

### Product and delivery
- Taken from idea to **Google Play (internal testing)**: signed release bundles, store listing, Data safety form, [privacy policy](docs/privacy-policy.md) and in-app [account deletion](docs/delete-account.md).
- **Beta guardrails.** Verified email is required for AI features, there is a per-user interaction quota and a daily image budget, and guests can browse without an account.
- Shipped in steady increments, each with a [demo video](https://www.youtube.com/playlist?list=PL3z3ETRVg-c4teb_hZ8OzLwx7ySJKoB1Q).

## Tech stack

| Area | Technologies |
|---|---|
| App | Kotlin, Jetpack Compose, Navigation Compose, Coroutines/Flow, MVVM |
| Data | Cloud Firestore, Firebase Auth, Firebase App Check (Play Integrity), Cloud Storage |
| Backend | FastAPI on Cloud Run, MCP server, OpenTelemetry tracing (Langfuse) |
| AI | LLM text completions, image generation, text-to-speech, Veo video (`rotw-job`) |
| Quality | JUnit unit tests, Firestore/Storage rule tests in the emulators, ktlint, GitHub Actions |

## Getting started

Building the app needs a Firebase project and a running chef-backend. See the **[developer guide](docs/DEVELOPMENT.md)** for setup, build, release and emulator tests.

## Contact

Chef is owned, operated and maintained by Karl Enberg as a private individual.
Questions, feedback or job opportunities: humlekottekonsult@gmail.com

Licensed under the [Apache License 2.0](LICENSE).
