# Test run — 2026-12-11 (Phase 4 final verification)

- **Branch**: `gss-e2e-final` (branched from `origin/gss-bootstrap` at `592b18f`, targeting `gss-submission`)
- **Environment**: Linux x64, Java 21.0.13.1 (Eclipse Adoptium), Maven 3.10.3, Node v24.22.3 (CI uses Node 26), Playwright 1.66.0, k6 v2.4.0, H2 in-memory (`SPRING_PROFILES_ACTIVE=dev`)
- **Commit**: see the PR head on `gss-e2e-final`; CI check results are attached on the PR.

## Executive Summary & Go/No-Go Status

**Verdict: GO** — All automated quality gates passed with 0 failures, 0 skipped tests, 0 accessibility violations (`serious`/`critical`), 0 leaked secrets, JaCoCo coverage well above the 80% threshold (99.55% line / 96.34% branch), and k6 load/stress latency well below the 500 ms p95 SLA (2.13 ms p95 at 50 VUs, 0.00% errors).

| # | Suite | Command | Result |
| - | ----- | ------- | ------ |
| 1 | Backend build, unit + integration + API + contract + security + Flyway, JaCoCo gate | `mvn -B verify` | **PASS** — 33 suites, 274 tests, 0 failures, 0 errors, 0 skipped; Line 99.55%, Branch 96.34% (>= 80% gate) |
| 2 | Frontend format / lint / typecheck / unit | `npm ci && npm run format:check && npm run lint && npm run typecheck && npm test` | **PASS** — Prettier, ESLint, `tsc --noEmit` clean; Vitest 19 files, 134 tests passed |
| 2b | Frontend production build | `npm run build` | **PASS** — Next.js 16.5.1 (Turbopack), 17/17 routes built |
| 3 | OpenAPI contract check | `OpenApiContractTest` (part of backend suite) | **PASS** — 1/1; live `/v3/api-docs` matches `docs/openapi.yaml` |
| 4 | Playwright E2E full suite (`chromium`) | `npm run typecheck && npx playwright test --project=chromium` | **PASS** — 47/47 passed across 8 specs (verified twice consecutively: 10.3s, 9.1s) |
| 4b | Playwright smoke + security (`mobile-chrome`) | `npx playwright test --grep @smoke --project=mobile-chrome` | **PASS** — 12/12 passed (1.8s) |
| 5 | k6 smoke (`TC-LOAD-001`) | `k6 run load/smoke.js` | **PASS** — 168/168 checks (100%), p95 65.77 ms, 0.00% errors (84 reqs) |
| 5b | k6 normal load (`TC-LOAD-002`, 50 VUs) | `k6 run load/load.js` | **PASS** — 30,824/30,824 checks (100%), p95 2.13 ms, 0.00% errors (17,597 reqs) |
| 5c | k6 stress (`TC-LOAD-003`, up to 200 VUs) | `k6 run load/stress.js` | **PASS** — 343,320/343,320 checks (100%), p95 1.52 ms, 0.00% errors (200,021 reqs; 0 5xx below 50 VUs) |
| 6 | Repository checks | `./scripts/check-repo.sh` | **PASS** — all 9 required repository docs and configs verified |
| 7 | Secret scan | `gitleaks dir .` (clean tree) & `gitleaks git` | **PASS** — 0 leaks found |

## Backend Test & Coverage Breakdown

### JaCoCo Coverage (`backend/target/site/jacoco/jacoco.xml`)

| Metric | Covered | Total | Coverage | Gate |
| ------ | ------- | ----- | -------- | ---- |
| Line | 1,552 | 1,559 | **99.55%** | >= 80.00% (PASS) |
| Branch | 474 | 492 | **96.34%** | >= 80.00% (PASS) |
| Instruction | 7,416 | 7,468 | 99.30% | — |
| Complexity | 696 | 718 | 96.94% | — |
| Method | 465 | 470 | 98.94% | — |
| Class | 106 | 106 | 100.00% | — |

### Surefire Suites (33 suites, 274 tests, 0 failures, 0 skipped)

| Category | Suites | Tests |
| -------- | ------ | ----- |
| Auth & Users | `AuthControllerTest` (29), `PasswordResetFlowTest` (8), `LoggingResetTokenSenderTest` (1), `UndeliveredResetTokenSenderTest` (1), `UserControllerTest` (7), `UserServiceTest` (13), `UsersAuthApiTestSuite` (20) | 79 |
| Tasks | `TaskControllerTest` (8), `TaskStatusTest` (18), `TaskApiTestSuite` (13) | 39 |
| Issues | `IssueControllerTest` (8), `IssueStatusTest` (2), `IssueApiTestSuite` (10) | 20 |
| Feedback | `FeedbackControllerTest` (5), `FeedbackServiceTest` (10), `FeedbackApiTestSuite` (31) | 46 |
| Notes | `NoteControllerTest` (7), `NoteServiceTest` (14), `NoteApiTestSuite` (6) | 27 |
| Dashboard & Reports | `DashboardControllerTest` (5), `ReportControllerTest` (7), `CsvFormatterTest` (10), `DashboardReportsApiTestSuite` (7) | 29 |
| Security, Contract, DB, Core | `SecurityMatrixTest` (10), `SecurityConfigTest` (6), `AccessScopeServiceTest` (5), `AuthPropertiesTest` (2), `OpenApiContractTest` (1), `FlywayMigrationTest` (2), `GlobalExceptionHandlerTest` (4), `PageResponseTest` (1), `HealthControllerTest` (2), `OnboardingDiaryApplicationTests` (1) | 34 |
| **Total** | **33 suites** | **274** |

## Frontend Verification

- `npm ci`: 507 packages installed, 0 vulnerabilities
- `npm run format:check`: Prettier clean
- `npm run lint`: ESLint clean
- `npm run typecheck`: `next typegen && tsc --noEmit` clean
- `npm test`: Vitest **19 test files, 134 tests passed**, 0 failed
- `npm run build`: Next.js 16.5.1 (Turbopack) production build succeeded (17/17 routes generated)

## Playwright E2E Results (Real Backend + Real Frontend Proxy)

All specs ran against the real Spring Boot backend (`SPRING_PROFILES_ACTIVE=dev`) and production Next.js frontend (`BACKEND_URL=http://localhost:8080`, MSW disabled).

| Spec | Project | Passed | Failed | Coverage |
| ---- | ------- | ------ | ------ | -------- |
| `tests/smoke.spec.ts` | `chromium` | 6 | 0 | `TC-SMOKE-001`..`TC-SMOKE-006` (auth shell, health, a11y) |
| `tests/users.spec.ts` | `chromium` | 11 | 0 | `TC-AUTH-011`..`TC-AUTH-015`, `TC-USR-001`..`TC-USR-006` |
| `tests/tasks.spec.ts` | `chromium` | 5 | 0 | `TC-TASK-001`..`TC-TASK-005` |
| `tests/issues.spec.ts` | `chromium` | 5 | 0 | `TC-ISS-001`..`TC-ISS-005` |
| `tests/feedback.spec.ts` | `chromium` | 4 | 0 | `TC-FB-001`..`TC-FB-004` |
| `tests/notes.spec.ts` | `chromium` | 5 | 0 | `TC-NOTE-001`..`TC-NOTE-005` |
| `tests/dashboard-reports.spec.ts` | `chromium` | 5 | 0 | `TC-DASH-001`, `TC-DASH-002`, `TC-RPT-001`..`TC-RPT-003` |
| `tests/security.spec.ts` | `chromium` | 6 | 0 | `TC-SEC-101`..`TC-SEC-105`, `TC-SEC-107`, `TC-SEC-109`, `TC-SEC-110` |
| **Total (`chromium`)** | **8 specs** | **47** | **0** | **100% pass (verified across 2 full runs)** |
| `@smoke` (`smoke.spec.ts` + `security.spec.ts`) | `mobile-chrome` (Pixel 7) | 12 | 0 | Responsive + security smoke verified |

## Security Matrix Summary (`TC-SEC-101`..`TC-SEC-110`)

Verified in backend `SecurityMatrixTest` (10/10) and Playwright `tests/security.spec.ts` (6/6 across `chromium` and `mobile-chrome`):

| Test Case | Verification | Result |
| --------- | ------------ | ------ |
| `TC-SEC-101` | Every non-public `/api/v1` endpoint in `openapi.yaml` rejects unauthenticated requests with `401 application/problem+json` | PASS |
| `TC-SEC-102` | Role matrix enforces `403 application/problem+json` for disallowed roles across all features | PASS |
| `TC-SEC-103` | Tampered, expired, and wrong-signature JWTs rejected with `401` | PASS |
| `TC-SEC-104` | Active JWT of a deactivated user immediately rejected with `401` | PASS |
| `TC-SEC-105` | Cross-recruit IDOR across tasks, issues, feedback, and notes returns `404` | PASS |
| `TC-SEC-106` | Manager accessing unassigned recruit's tasks, issues, feedback, users, or reports returns `404` | PASS |
| `TC-SEC-107` | Private diary note requested by manager or admin returns `404` and is excluded from lists | PASS |
| `TC-SEC-108` | Reused, expired, or invalid password reset tokens return `400`; forgot-password returns uniform `202` | PASS |
| `TC-SEC-109` | No API response body exposes `passwordHash`, `password_hash`, bcrypt digests, or raw reset tokens | PASS |
| `TC-SEC-110` | HTML/script payloads and SQL meta-characters are stored safely without 500s and rendered escaped in the UI | PASS |

## k6 Load & Stress Results (vs SLA: p95 < 500 ms, errors < 1%)

| Test | Script | Profile | Requests | Throughput | Avg Latency | p90 Latency | p95 Latency | Max Latency | Error Rate | Checks | SLA Verdict |
| ---- | ------ | ------- | -------- | ---------- | ----------- | ----------- | ----------- | ----------- | ---------- | ------ | ----------- |
| `TC-LOAD-001` | `load/smoke.js` | 1 VU, 30s | 84 | 2.80 req/s | 23.95 ms | 65.46 ms | **65.77 ms** | 73.56 ms | **0.00%** (0/84) | 168/168 (100%) | **PASS** |
| `TC-LOAD-002` | `load/load.js` | 50 VUs (30s ramp / 1m hold / 15s down) | 17,597 | 166.58 req/s | 1.25 ms | 1.73 ms | **2.13 ms** | 64.76 ms | **0.00%** (0/17,597) | 30,824/30,824 (100%) | **PASS** |
| `TC-LOAD-003` | `load/stress.js` | 50 -> 100 -> 150 -> 200 VUs (4m0s) | 200,021 | 831.98 req/s | 0.89 ms | 1.26 ms | **1.52 ms** | 74.23 ms | **0.00%** (0/200,021; 0/6,965 below 50 VUs; 0 5xx) | 343,320/343,320 (100%) | **PASS** |

*Note: Runs executed against the local H2 in-memory database (`dev` profile); no breaking point was observed up to 200 VUs.*

## Bugs Found & Fixed During Phase 4

| Area | Bug | Fix |
| ---- | --- | --- |
| Frontend (`frontend/src/features/tasks/TaskFormModal.tsx`) | `TaskFormModal` stayed mounted while closed and reset form values in a post-render `useEffect`, causing a race where opening the edit modal and typing immediately (as in `TC-TASK-002`) was overwritten back to the original task values before submit. | Return `null` when `!open` and render an inner `TaskFormModalContent` keyed by `task?.id ?? "new"` so React Hook Form initializes synchronously with `defaultValuesFor(task)` and no `useEffect` reset races with user input. |
| E2E (`e2e/tests/dashboard-reports.spec.ts`) | Under parallel Playwright workers (`fullyParallel: true`), `TC-DASH-001` and `TC-DASH-002` read counts for the shared seeded recruit before navigating, racing with `feedback.spec.ts` / `tasks.spec.ts` mutating the same recruit concurrently. | Isolated `TC-DASH-001` by signing up a dedicated recruit via `/api/v1/auth/signup` and verifying exact counts (`1/1/1/0/0/0`); updated `TC-DASH-002` to capture the browser's live `/api/v1/dashboard/summary` and `/api/v1/dashboard/recruits` responses via `page.waitForResponse` and assert the UI matches those payloads. |
