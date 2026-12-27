# Case study: Chef

Chef is a recipe app with an AI assistant: an Android app (Kotlin, Jetpack Compose, Firebase), a
[backend](https://github.com/AlltidSemester1337/chef-backend) (FastAPI on Cloud Run) and an MCP
server that lets Claude search and save recipes. I do all the engineering and operations; Amanda
Enberg is the product designer. It has a handful of testers on Google Play's internal testing
track, so nothing here has been proven at scale.

The [README](../README.md) describes what exists. This page covers three decisions: the options,
the choice, what happened and what I would change.

## 1. Changing database before building the backend

**Problem.** The app stored everything in Firebase Realtime Database. A backend and an MCP server
were next, and whatever database they were built against would be expensive to change later.

**Options.** Build the backend on the existing database, or move to Cloud Firestore first. For the
move itself: run both databases side by side, or cut over once.

**Choice.** Firestore first, with a single cut-over. Realtime Database is still supported, but it
sorts or filters on one field per query. I wanted room for more in recipe search: tags, combined
filters and, later, vector search. Cost did not decide it, since both were expected to stay within
the free tier at this size. The price was rewriting eight repository classes and moving the data.

I did not want two databases in parallel, and testers had to update to the new version, so no old
version needed support. The repository interfaces stayed unchanged, so the rest of the app did not notice the swap
([chef#87](https://github.com/AlltidSemester1337/chef/pull/87)). The
[migration script](../firestore-tools/migration/migrate.js) runs dry by default, can be run again
without creating duplicates and verifies the result. It was rehearsed twice on a real backup in the
emulator.

**Result.** Before the cut-over, a test copy in production Firestore matched on all 116 documents
([chef#87](https://github.com/AlltidSemester1337/chef/pull/87)), and the cut-over itself ran with
full verification ([chef#88](https://github.com/AlltidSemester1337/chef/pull/88)). The old database was emptied and
closed the same day, earlier than the planned 30 days, with the backups kept
([chef#90](https://github.com/AlltidSemester1337/chef/pull/90)).

**What I would change.** I ported the security rules with the same semantics and the reads as they
were. That made the migration easy to verify, and it carried two weaknesses into the new database:
the rules did not validate the shape of shared recipes, and screens read the whole collection. A
security audit found both. Fixing them later meant
[rule validation](https://github.com/AlltidSemester1337/chef/pull/92),
[bounded queries](https://github.com/AlltidSemester1337/chef/pull/110) and a
[staged rule deploy](https://github.com/AlltidSemester1337/chef/pull/114), because older app
versions depended on the unbounded read. Next time I would treat a migration as the cheapest moment
to tighten the contract.

## 2. Taking the AI keys out of the app

**Problem.** A release build on the testing track contained credentials and database exports that
anyone with the file could read. Provider API keys were also compiled into the app, where code
shrinking does not hide them.

**Options.** Remove the files, rotate and restrict the keys, and carry on. Or move every call that
needs a secret behind a server I control.

**Choice.** Both, in that order. First, rotated keys, a
[build task that fails](https://github.com/AlltidSemester1337/chef/pull/85) if anything unexpected
is about to be packaged and a replacement build. Then a backend that verifies a Firebase ID
token and an App Check token, holds the keys and prompts, and enforces the quota. The app names a
*purpose* such as `chat`; it cannot send its own system prompt or model settings
([chef-backend#3](https://github.com/AlltidSemester1337/chef-backend/pull/3),
[chef#91](https://github.com/AlltidSemester1337/chef/pull/91)). The database stays directly
accessible to the app under tested security rules; only secrets, AI calls and domain logic moved to
the server.

**Result.** The app holds no AI keys or prompts and never calls a model directly. Changing model no
longer needs an app release
([example](https://github.com/AlltidSemester1337/chef-backend/pull/25)). The price is a second
repository and a service to operate.

**What I would change.** I moved text and speech first. Two AI calls stayed in the app, protected
by App Check: image generation and cooking resources. App Check shows that the request comes from the real app, not that one user
is within budget. An audit pointed this out, and it took a
[second round](https://github.com/AlltidSemester1337/chef/pull/97) to move them. I would list every billable call and give each a per-user limit in the first round. And
of course: server-side keys from the first version.

## 3. An MCP server, tested by what a model does with it

**Problem.** I wanted the recipe collection usable from Claude. Unit tests can show that a tool
works, but not that a model picks the right tool with the right arguments, or that it leaves
`save` alone when the user only asked a question.

**Options.** For sign-in, Firebase Authentication is not an OAuth authorization server, so Claude
could not use it directly. That left running my own on top of it, an external provider such as Auth0
or WorkOS, or personal access tokens. For quality: try it by hand, or write evaluations that run a
real model against the server.

**Choice.** For sign-in, the backend is its own
[OAuth authorization server](https://github.com/AlltidSemester1337/chef-backend/pull/9). It was the
most code of the three, but users sign in with the Chef account they already have. An external
provider meant less code, but one more company handling personal data and accounts matched by email
address, which is fragile. Personal tokens were the quickest way to start, but would have been
replaced later. For quality,
[evaluations](https://github.com/AlltidSemester1337/chef-backend/blob/main/tests/test_tool_evals.py)
with made-up recipes. They check outcomes (which tools, which arguments, what was saved), not
wording. They started as a manual run
([chef-backend#20](https://github.com/AlltidSemester1337/chef-backend/pull/20)) and now run
[in CI](https://github.com/AlltidSemester1337/chef-backend/blob/main/.github/workflows/evals.yml)
for changes that can affect them. Models vary, so each case runs three times and two must pass;
where one mistake is too many, all three must. CI gets a short-lived token instead of a stored API
key.

**Result.** The evaluations found real problems in the tool descriptions, which are the interface a
model reads. A model asked for confirmation after the user had already said "create and save". Later,
in one run of three, it saved a variant when the user only wanted to see one
([chef-backend#31](https://github.com/AlltidSemester1337/chef-backend/pull/31)). Both were fixed by
rewording. A full run costs about USD 0.03 with the default model. Running the server also turned up
a cost problem no test would have: an idle client kept a connection open and a Cloud Run instance
billed ([chef-backend#11](https://github.com/AlltidSemester1337/chef-backend/pull/11)).

**What I would change.** The evaluations came after the tools were already in use. I would write
the first few cases together with the first tool. The set is also small and single-turn.

## How I work with an AI agent

I wrote most of the first versions of the app myself. Today
[Claude Code](https://claude.com/claude-code) writes roughly 90–95% of the code in both repositories.
The division is:

- **I decide** the scope, the architecture and the trade-offs, such as the backend stack, the
  sign-in design and usage limits. I approve cloud changes, merge pull requests and release.
- **The agent** explores the code, proposes options, implements with tests, runs the checks and
  opens pull requests. It follows written rules in
  [`CLAUDE.md`](../CLAUDE.md): tests with every change, a backup before any data change, no secrets
  in the repository.
- **I review every change.** I read all code at an overview level and run manual acceptance tests.
  For some changes in sensitive areas (AI integrations, the database, security) I go through every
  line and run a separate security review with Claude.
- **In the backend I also write parts myself**, to learn them: mainly MCP tools and evaluation
  cases, which the agent then reviews
  ([working agreement](https://github.com/AlltidSemester1337/chef-backend/blob/main/CLAUDE.md#working-agreements)).
  The database migration in decision 1 was written by the agent.
- **Checks do not rely on the agent's word:** [CI](../.github/workflows/pr-checks.yml), rule tests
  in the Firebase emulators, written [review instructions](../REVIEW.md) and manual testing on a
  phone. Device testing has caught what automated tests missed, such as recipes listed in the wrong
  order after the migration.
