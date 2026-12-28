# Security

## Reporting a vulnerability

GitHub is the preferred channel:

- **Sensitive findings**, anything that could be used against Chef or its users: report them
  privately for the [app](https://github.com/AlltidSemester1337/chef/security/advisories/new) or the
  [backend](https://github.com/AlltidSemester1337/chef-backend/security/advisories/new). Only the
  maintainer can see the report.
- **Other security problems**, such as hardening suggestions:
  [open an issue](https://github.com/AlltidSemester1337/chef/issues/new) with "Security" in the
  title. Issues are public and are triaged automatically.

If you do not use GitHub, email **humlekottekonsult@gmail.com** with "Security" in the subject.
Emails are handled manually.

Describe what you found, how to reproduce it and which version you used. Please do not put details
of a sensitive finding in a public issue, and do not access other people's data while testing.

Chef is a small private project in beta, so there is no bug bounty and no guaranteed response
time.

## Scope

This covers the Android app, the Firestore and Storage rules and the batch job in this repository,
and [chef-backend](https://github.com/AlltidSemester1337/chef-backend). Only the latest released app
version is supported.

## Security assessments

Two assessments have been made: the first by an independent security consultant, the second with the
Claude Security plugin for [Claude Code](https://claude.com/claude-code). Both were source code
assessments, **not** certified audits or penetration tests.

| | Date | Version | Scope |
|---|---|---|---|
| 1 | 2026-10-16 | commit `cbdbd3c3` | Automated scanning and agent-assisted code review of the Android app, the recipe-of-the-month job, the database rules, the migration tooling, build files, CI workflows and git history |
| 2 | 2026-10-24 | release 4.2.0 (`3a941a4a`) | Static analysis against OWASP MASVS v2, with proof-of-concept tests in the Firebase emulator |

Neither covered Firebase and Google Cloud console settings or the internals of third-party
services. The first did not test the running app.

## Fixed findings

| Finding | Severity | Fixed in |
|---|---|---|
| Third-party API keys were compiled into the app. The keys were also revoked in the providers' consoles. | High | [#91](https://github.com/AlltidSemester1337/chef/pull/91), [#97](https://github.com/AlltidSemester1337/chef/pull/97) |
| The shared recipe collection accepted any fields, types and sizes. | High | [#92](https://github.com/AlltidSemester1337/chef/pull/92), further tightened in [#112](https://github.com/AlltidSemester1337/chef/pull/112) |
| AI calls made directly from the app, and a usage quota decided by the client, allowed use outside any per-user limit. | High | [#91](https://github.com/AlltidSemester1337/chef/pull/91), [#97](https://github.com/AlltidSemester1337/chef/pull/97), [chef-backend#3](https://github.com/AlltidSemester1337/chef-backend/pull/3), [chef-backend#5](https://github.com/AlltidSemester1337/chef-backend/pull/5), [chef-backend#6](https://github.com/AlltidSemester1337/chef-backend/pull/6) |
| Storage rules were not in the repository and allowed clients more than they needed. | Medium | [#94](https://github.com/AlltidSemester1337/chef/pull/94), [#100](https://github.com/AlltidSemester1337/chef/pull/100) |
| Screens and the monthly job read the whole recipe collection, and any signed-in user could list all of it. | Medium | [#110](https://github.com/AlltidSemester1337/chef/pull/110), [#111](https://github.com/AlltidSemester1337/chef/pull/111), [#114](https://github.com/AlltidSemester1337/chef/pull/114), [chef-backend#30](https://github.com/AlltidSemester1337/chef-backend/pull/30) |
| Deleting the account in the app left the user's chat history, preferences, lists and recipes behind. The backend now deletes them. Saved recipes stay shared, without a link to the account. | Medium | [#122](https://github.com/AlltidSemester1337/chef/pull/122), [chef-backend#35](https://github.com/AlltidSemester1337/chef-backend/pull/35) |
| Release builds wrote user content, such as the preference summary, to the device log. | Low | [#92](https://github.com/AlltidSemester1337/chef/pull/92) |
| Google API keys in the committed mock Firebase configuration. These are public sample values. | Info | No change needed |

Where the two assessments rated the same issue differently, the higher rating is shown. Other items
from the assessments are tracked privately.

## Before the assessments

On 2026-10-06 it turned out that a release build on the internal testing track contained
credentials and database exports. The credentials were deleted or rotated, a
[build guard](https://github.com/AlltidSemester1337/chef/pull/85) was added, and the AI keys were
later moved to the backend.

## What holds up

The second assessment confirmed that each user's private data is isolated from other users, that
the backend requires both a Firebase ID token and an App Check token, and that the release build is
shrunk, not debuggable, does not allow cleartext traffic and contains no secrets.

## Privacy

See the [privacy policy](docs/privacy-policy.md) and
[how to delete your account and data](docs/delete-account.md).
