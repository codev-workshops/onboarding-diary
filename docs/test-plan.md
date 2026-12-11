# Test plan

Test levels, counts and scope for the MVP features in [user-stories.md](./user-stories.md). Tooling, commands and CI
wiring are in [testing.md](./testing.md); individual cases are added to
[testing/test-cases.md](./testing/test-cases.md) with each feature PR, using the IDs below.

## Levels

| Level | Tool | Target | Count | Runs in |
| ----- | ---- | ------ | ----- | ------- |
| API unit / integration | JUnit 5, MockMvc, Spring Security Test (`@WithMockUser`/JWT), H2 + Flyway | Controllers, services, validation, status transitions, scoping, repositories | ~60 | Every PR (`./mvnw test`, 80% JaCoCo gate) |
| E2E | Playwright (+ axe-core), `data-testid` / role selectors, page objects in `e2e/pages` | User journeys through the Next.js UI against the real backend | ~25 | Every PR: `@smoke` on Chromium; nightly: `@regression` on all projects |
| Security | MockMvc + Playwright `request` | AuthN/AuthZ matrix, IDOR/scoping, token and reset abuse, input handling | ~10 | Every PR |
| Load | k6 (`load/`) | Latency/error thresholds: p95 < 500 ms, < 1% errors | ~3 | Manual / nightly |

Frontend unit tests (Vitest + RTL + MSW) are written per component alongside features and are not counted here.

## Per-feature case counts

| Feature | ID prefix | API unit | E2E | Security | Load |
| ------- | --------- | -------: | --: | -------: | ---: |
| Auth (login, logout, password change/forgot/reset) | `TC-AUTH` | 10 | 4 | 3 | — |
| Users (admin CRUD, manager link, deactivate) | `TC-USR` | 10 | 3 | 1 | — |
| Tasks (CRUD, status transitions, filters) | `TC-TASK` | 12 | 5 | 2 | 1 |
| Issues + comments | `TC-ISS` | 10 | 4 | 1 | — |
| Feedback | `TC-FB` | 6 | 3 | 1 | — |
| Notes (privacy) | `TC-NOTE` | 6 | 3 | 1 | — |
| Dashboard + reports | `TC-DASH` / `TC-RPT` | 6 | 3 | 1 | 2 |
| **Total** | | **60** | **25** | **10** | **3** |

## Scope per feature

| Feature | API unit / integration focus | E2E journeys |
| ------- | ---------------------------- | ------------ |
| Auth | Login success/fail/inactive, JWT claims, `mustChangePassword`, password policy, forgot always `202`, reset valid/expired/used, change needs current password | Login → dashboard; wrong password; forced first-login change; forgot → reset → login |
| Users | Create (unique email `409`), list filters/paging, update role rules, assign manager (only RECRUIT→MANAGER), deactivate/reactivate, no `passwordHash` in DTO | Admin creates recruit and assigns manager; deactivate user blocks login; manager sees own recruits |
| Tasks | Create by recruit/manager/admin, validation (title, category enum), each allowed/blocked transition (`409`), `completed_at` set/cleared, filters + overdue, edit/delete ownership | Recruit adds task; moves to `DONE`; filters list; manager creates task for recruit; overdue badge |
| Issues | Create (auto-assign manager), status transitions, recruit close/reopen, comment CRUD + ownership, participant scoping | Recruit raises issue; manager comments and resolves; recruit closes; filter by status |
| Feedback | Direction derived from role, recipient must be own manager/recruit, rating 1–5, immutability, admin delete | Manager gives feedback; recruit sees it and replies with feedback; admin deletes |
| Notes | Private default, shared visible to manager only, admin cannot read private, search/date filter, author-only edit | Recruit writes private note; shares one; manager sees only shared note |
| Dashboard / reports | Counts per role match underlying data, completion %, issue aging buckets, CSV `Content-Type` + header row | Recruit dashboard numbers; manager dashboard per recruit; download CSV report |

## Security cases (`TC-SEC-1xx`)

| ID | Case | Expected |
| -- | ---- | -------- |
| TC-SEC-101 | Every `/api/v1` endpoint without token (generated from `openapi.yaml`) | `401` problem+json, except the public auth endpoints (G13) |
| TC-SEC-102 | Role matrix: each endpoint called with each disallowed role | `403` problem+json |
| TC-SEC-103 | Tampered, expired and wrong-signature JWT | `401` |
| TC-SEC-104 | Token of a deactivated user | `401` |
| TC-SEC-105 | Recruit A reads/updates recruit B's task by ID (IDOR) | `404` (G17) |
| TC-SEC-106 | Manager accesses a recruit who is not theirs (tasks, issues, feedback, users) | `404` |
| TC-SEC-107 | Private note requested by manager and admin | `404`; never in lists |
| TC-SEC-108 | Reset token reused, expired, or for another user | `400`; forgot response identical for unknown email |
| TC-SEC-109 | No response body or log line contains `password_hash` or a raw reset token (outside the dev sender) | Pass |
| TC-SEC-110 | HTML/script and SQL meta-characters in titles/bodies | Stored as text, rendered escaped; no `500` |

## Load cases (`TC-LOAD`)

| ID | Script | Scenario | Thresholds |
| -- | ------ | -------- | ---------- |
| TC-LOAD-001 | `load/smoke.js` | 1 VU: login → dashboard → list tasks | p95 < 500 ms, < 1% errors |
| TC-LOAD-002 | `load/load.js` | 50 VUs mixed: recruits list/update tasks and notes, managers view dashboard | p95 < 500 ms, < 1% errors |
| TC-LOAD-003 | `load/stress.js` | Step to 200 VUs incl. report generation; find break point | Record p95/errors; no `5xx` below 50 VUs |

## Entry / exit criteria

- Entry: feature PR has its stories' acceptance criteria and `openapi.yaml` updated first.
- Exit per PR: all API, security and `@smoke` E2E green in CI; JaCoCo ≥ 80% line and branch; contract test green;
  new cases recorded in `testing/test-cases.md`.
- Release exit: full `@regression` on Chromium, Firefox, WebKit and Pixel 7; load thresholds met; run report in
  [reports/](./reports/).
