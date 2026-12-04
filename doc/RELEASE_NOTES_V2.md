# Onboarding Diary V2 — Release Notes

V2 adds email, two-factor sign-in, account recovery, Admin-managed reference data and work management on top of V1. Scope is Part B of `doc/PROJECT_PLAN.md` (Epics 10–17); items not in that plan moved to V3 in `doc/REQUIREMENTS.md`.

## Highlights

| Area | What's new | PR |
|---|---|---|
| Platform (Epic 10) | SMTP mail gateway, Admin Notifications page with nav badge, SMTP health check, expired-data cleanup job, configurable business time zone | [#165](https://github.com/codev-workshops/onboarding-diary/pull/165) |
| Sign-up & two-factor (Epic 11) | Allowed sign-up email domains; authenticator-app (TOTP) sign-in with per-role `NOT_AVAILABLE` / `OPTIONAL` / `MANDATORY` policy; 10 single-use recovery codes; Admin reset; emergency reset by environment variable | [#166](https://github.com/codev-workshops/onboarding-diary/pull/166) |
| Account recovery (Epic 12) | Optional email verification; Forgot / Reset Password; Admin-set temporary passwords with forced change at sign-in; User Account Detail page | [#167](https://github.com/codev-workshops/onboarding-diary/pull/167) |
| Reference data (Epic 13) | Admin screens for Departments and Task Categories: add, rename, deactivate, delete when unused | [#168](https://github.com/codev-workshops/onboarding-diary/pull/168) |
| Task creator & assignee (Epic 14) | Task owner split into creator and assignee; views, filters, Dashboard, reports and CSV follow the assignee | [#169](https://github.com/codev-workshops/onboarding-diary/pull/169) |
| Work management (Epic 15) | Manager-assigned tasks; task–issue links with automatic Blocked status; comments; Manager acknowledge & close; change history; due dates, estimates and time tracking; Kanban Task Board | [#170](https://github.com/codev-workshops/onboarding-diary/pull/170), [#171](https://github.com/codev-workshops/onboarding-diary/pull/171), [#172](https://github.com/codev-workshops/onboarding-diary/pull/172), [#173](https://github.com/codev-workshops/onboarding-diary/pull/173), [#174](https://github.com/codev-workshops/onboarding-diary/pull/174) |
| Dashboard (Epic 16) | Tasks by Priority / Open Issues by Severity pie charts; Admin System row (SMTP warning, Pending Accounts, Awaiting Email Verification, Unacknowledged Notifications) that ignores filters; Blocked and Overdue counters | [#157](https://github.com/codev-workshops/onboarding-diary/pull/157), [#175](https://github.com/codev-workshops/onboarding-diary/pull/175) |
| QA & docs (Epic 17) | Cross-feature regression test, operations runbook, these notes | this PR |

## Upgrade notes

- **Database:** Liquibase applies the V2 changesets on start-up for H2, PostgreSQL and MariaDB. Existing tasks keep their owner as both creator and assignee. Back up the database first.
- **New required secret outside `dev`/`test`:** `APP_SECURITY_TOTP_ENCRYPTION_KEY` (`openssl rand -base64 32`). Keep it; changing it invalidates every two-factor enrollment.
- **Email is optional.** Without `APP_MAIL_HOST`, email verification and Forgot Password stay unavailable and everything else works as before.
- **API change:** `GET /api/dashboard` moves `pendingUsersCount` into an Admin-only `system` object (`pendingAccounts`), and `tasks` gains `blocked` and `overdue`.
- **API change:** task responses replace `ownerId` / `ownerName` / `ownerEmail` with `creatorId`, `creatorName`, `assigneeId`, `assigneeName` and `assigneeEmail`; the Task Log `recruit_id` filter is now `assignee_id`.
- Every setting is in the [README configuration reference](../README.md#configuration); day-2 procedures are in [`doc/OPERATIONS.md`](OPERATIONS.md).

## Known limitations

- No built-in login rate limiting; put an edge proxy or WAF limit on `/api/auth/**`.
- Admin security actions are recorded only in `INFO` logs.
- Deferred to V3: additional reports, global search, onboarding checklists, trend charts (see `doc/REQUIREMENTS.md`).
