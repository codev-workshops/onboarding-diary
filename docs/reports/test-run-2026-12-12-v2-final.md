# Test run — 2026-12-12 (Wave 4 V2 final verification)

- **Branch**: `gss-e2e-v2-final` (branched from `origin/gss-bootstrap` at `1089de4`, targeting `gss-submission`)
- **Environment**: Linux x64, Java 21.0.13.1 (Eclipse Adoptium), Maven 3.10.3, Node v24.22.3 (CI uses Node 26), Playwright 1.66.0, k6 v2.4.0, gitleaks 8.30.1, H2 in-memory (`SPRING_PROFILES_ACTIVE=dev`)
- **Commit**: see the PR head on `gss-e2e-v2-final`; CI check results are attached on the PR.

## Executive Summary & Go/No-Go Status

**Verdict: GO** — All V2 automated quality gates passed with 0 failures, 0 skipped tests, 0 accessibility violations (`serious`/`critical`), 0 leaked secrets, JaCoCo coverage well above the 80% threshold (99.63% line / 95.95% branch), full 11-spec Playwright E2E regression green across two consecutive runs (57/57 on `chromium`, 12/12 `@smoke` on `mobile-chrome`), and k6 load latency well below the 500 ms p95 SLA (1.82 ms p95 mixed 50-VU load, 2.04 ms p95 targeted 50-VU global search, 0.00% errors).

| # | Suite | Command | Result |
| - | ----- | ------- | ------ |
| 1 | Backend build, unit + integration + API + contract + security + Flyway, JaCoCo gate | `mvn -B verify` | **PASS** — 38 suites, 315 tests, 0 failures, 0 errors, 0 skipped; Line 99.63%, Branch 95.95% (>= 80% gate) |
| 2 | Frontend format / lint / typecheck / unit | `npm ci && npm run format:check && npm run lint && npm run typecheck && npm test` | **PASS** — Prettier, ESLint, `tsc --noEmit` clean; Vitest 22 files, 163 tests passed |
| 2b | Frontend production build | `npm run build` | **PASS** — Next.js 16.5.1 (Turbopack), 18/18 routes built |
| 3 | OpenAPI contract check | `OpenApiContractTest` (part of backend suite) | **PASS** — 1/1; live `/v3/api-docs` matches `docs/openapi.yaml` |
| 4 | Playwright E2E full suite (`chromium`) | `npm run typecheck && npx playwright test --project=chromium` | **PASS** — 57/57 passed across 11 specs (verified twice consecutively: 12.2s, 11.7s) |
| 4b | Playwright smoke + security (`mobile-chrome`) | `npm run test:smoke -- --project=mobile-chrome` | **PASS** — 12/12 passed (1.7s) |
| 5 | k6 smoke (`TC-LOAD-001`) | `k6 run load/smoke.js` | **PASS** — 168/168 checks (100%), p95 67.85 ms, 0.00% errors (84 reqs) |
| 5b | k6 normal load (`TC-LOAD-002`, 50 VUs) | `k6 run load/load.js` | **PASS** — 30,742/30,742 checks (100%), p95 1.82 ms, 0.00% errors (17,531 reqs) |
| 5c | k6 targeted global search (50 VUs) | `GET /api/v1/search?q=onboarding` (50 VUs) | **PASS** — 27,903/27,903 checks (100%), p95 2.04 ms, 0.00% errors (9,303 reqs) |
| 6 | Repository checks | `./scripts/check-repo.sh` | **PASS** — all 9 required repository docs and configs verified |
| 7 | Secret scan | `gitleaks detect --source . --no-git` & `gitleaks git --log-opts="origin/gss-submission..HEAD"` | **PASS** — 0 leaks found (working tree + 95 branch commits) |

## Backend Test & Coverage Breakdown

### JaCoCo Coverage (`backend/target/site/jacoco/jacoco.xml`)

| Metric | Covered | Total | Coverage | Gate |
| ------ | ------- | ----- | -------- | ---- |
| Line | 1,872 | 1,879 | **99.63%** | >= 80.00% (PASS) |
| Branch | 640 | 667 | **95.95%** | >= 80.00% (PASS) |
| Instruction | 9,019 | 9,073 | 99.40% | — |
| Complexity | 833 | 864 | 96.41% | — |
| Method | 519 | 524 | 99.05% | — |
| Class | 118 | 118 | 100.00% | — |

### Surefire Suites (38 suites, 315 tests, 0 failures, 0 errors, 0 skipped)

| Category | Suites | Tests |
| -------- | ------ | ----- |
| Auth & Users | `AuthControllerTest` (29), `PasswordResetFlowTest` (8), `LoggingResetTokenSenderTest` (1), `UndeliveredResetTokenSenderTest` (1), `UserControllerTest` (7), `UserServiceTest` (13), `UsersAuthApiTestSuite` (20) | 79 |
| Tasks | `TaskControllerTest` (8), `TaskStatusTest` (18), `TaskApiTestSuite` (13) | 39 |
| Issues | `IssueControllerTest` (8), `IssueStatusTest` (2), `IssueApiTestSuite` (10) | 20 |
| Feedback & Anonymous Feedback | `FeedbackControllerTest` (7), `FeedbackServiceTest` (14), `FeedbackApiTestSuite` (31), `AnonymousFeedbackApiTestSuite` (9) | 61 |
| Notes | `NoteControllerTest` (7), `NoteServiceTest` (14), `NoteApiTestSuite` (6) | 27 |
| Global Search | `SearchControllerTest` (5), `SearchHighlighterTest` (8), `SearchApiTestSuite` (8) | 21 |
| Dashboard & Reports | `DashboardControllerTest` (5), `ReportControllerTest` (8), `CsvFormatterTest` (11), `DashboardReportsApiTestSuite` (7) | 31 |
| Security, Contract, DB, Core | `SecurityMatrixTest` (10), `SecurityV2MatrixTest` (3), `SecurityConfigTest` (6), `AccessScopeServiceTest` (5), `AuthPropertiesTest` (2), `OpenApiContractTest` (1), `FlywayMigrationTest` (2), `GlobalExceptionHandlerTest` (4), `PageResponseTest` (1), `HealthControllerTest` (2), `OnboardingDiaryApplicationTests` (1) | 37 |
| **Total** | **38 suites** | **315** |

## Frontend Verification

- `npm ci`: 507 packages installed, 0 vulnerabilities
- `npm run format:check`: Prettier clean
- `npm run lint`: ESLint clean
- `npm run typecheck`: `next typegen && tsc --noEmit` clean
- `npm test`: Vitest **22 test files, 163 tests passed**, 0 failed
- `npm run build`: Next.js 16.5.1 (Turbopack) production build succeeded (18/18 routes generated)

## Playwright E2E Results (Real Backend + Real Frontend Proxy)

All specs ran against the real Spring Boot backend (`SPRING_PROFILES_ACTIVE=dev`) and production Next.js frontend (`BACKEND_URL=http://localhost:8080`, MSW disabled).

| Spec | Project | Passed | Failed | Coverage |
| ---- | ------- | ------ | ------ | -------- |
| `tests/smoke.spec.ts` | `chromium` | 6 | 0 | `TC-SMOKE-001`..`TC-SMOKE-006` (auth shell, health, a11y) |
| `tests/users.spec.ts` | `chromium` | 11 | 0 | `TC-AUTH-011`..`TC-AUTH-015`, `TC-USR-001`..`TC-USR-006` |
| `tests/tasks.spec.ts` | `chromium` | 5 | 0 | `TC-TASK-001`..`TC-TASK-005` |
| `tests/issues.spec.ts` | `chromium` | 5 | 0 | `TC-ISS-001`..`TC-ISS-005` |
| `tests/feedback.spec.ts` | `chromium` | 4 | 0 | `TC-FB-001`..`TC-FB-004` |
| `tests/anonymous-feedback.spec.ts` | `chromium` | 4 | 0 | `TC-ANON-001`..`TC-ANON-004` (submission, k-anonymity suppression/summary, a11y) |
| `tests/notes.spec.ts` | `chromium` | 5 | 0 | `TC-NOTE-001`..`TC-NOTE-005` |
| `tests/search.spec.ts` | `chromium` | 4 | 0 | `TC-SRCH-001`..`TC-SRCH-004` (top-bar popover, `/search` filters, privacy, a11y) |
| `tests/dashboard-reports.spec.ts` | `chromium` | 5 | 0 | `TC-DASH-001`, `TC-DASH-002`, `TC-RPT-001`..`TC-RPT-003` |
| `tests/security.spec.ts` | `chromium` | 6 | 0 | `TC-SEC-101`..`TC-SEC-105`, `TC-SEC-107`, `TC-SEC-109`, `TC-SEC-110` |
| `tests/security-v2.spec.ts` | `chromium` | 2 | 0 | `TC-SEC-112`, `TC-SEC-113` (V2 auth gates, search privacy, XSS escaping) |
| **Total (`chromium`)** | **11 specs** | **57** | **0** | **100% pass (verified across 2 consecutive full runs: 12.2s, 11.7s)** |
| `@smoke` (`smoke.spec.ts` + `security.spec.ts`) | `mobile-chrome` (Pixel 7) | 12 | 0 | Responsive + security smoke verified (1.7s) |

## Security Matrix Summary (`TC-SEC-101`..`TC-SEC-113`)

Verified in backend `SecurityMatrixTest` (10/10), `SecurityV2MatrixTest` (3/3), Playwright `tests/security.spec.ts` (6/6 across `chromium` and `mobile-chrome`), and `tests/security-v2.spec.ts` (2/2 on `chromium`):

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
| `TC-SEC-111` | Zero anonymous recruit identity leakage (ID, full name, email, timestamps) across feedback list/anti-probe, anonymous summary, reports (JSON & CSV), and search | PASS |
| `TC-SEC-112` | V2 auth gates reject unauthenticated (`401`) and unauthorized (`403`) calls with `application/problem+json`; manager and admin global search excludes recruit private notes (G9) and anonymous feedback | PASS |
| `TC-SEC-113` | XSS payloads (`<script>`, `<img onerror>`) in search query and matched tasks/notes/feedback render escaped in top-bar popover, `/search` results, and `/search` empty state with zero script execution | PASS |

## k6 Load Results (vs SLA: p95 < 500 ms, errors < 1%)

| Test | Target / Script | Profile | Requests | Throughput | Avg Latency | p90 Latency | p95 Latency | Max Latency | Error Rate | Checks | SLA Verdict |
| ---- | --------------- | ------- | -------- | ---------- | ----------- | ----------- | ----------- | ----------- | ---------- | ------ | ----------- |
| `TC-LOAD-001` | `load/smoke.js` | 1 VU, 30s | 84 | 2.79 req/s | 24.49 ms | 65.53 ms | **67.85 ms** | 116.26 ms | **0.00%** (0/84) | 168/168 (100%) | **PASS** |
| `TC-LOAD-002` | `load/load.js` | 50 VUs (30s ramp / 1m hold / 15s down) | 17,531 | 166.31 req/s | 1.14 ms | 1.55 ms | **1.82 ms** | 63.55 ms | **0.00%** (0/17,531) | 30,742/30,742 (100%) | **PASS** |
| Search 50-VU | `GET /api/v1/search?q=onboarding` | 50 VUs (10s ramp / 30s hold / 5s down) | 9,303 | 205.90 req/s | 1.24 ms | 1.73 ms | **2.04 ms** | 72.50 ms | **0.00%** (0/9,303) | 27,903/27,903 (100%) | **PASS** |

*Note: Runs executed against the local H2 in-memory database (`dev` profile).*

## Bugs Found & Fixed During Wave 4

| Area | Bug | Fix |
| ---- | --- | --- |
| E2E (`e2e/tests/security-v2.spec.ts`) | `TC-SEC-113` step 5 asserted `search-total-count` containing `"0 results"` for an unmatched XSS query, conflicting with `e2a48f2` where `SearchPageView.tsx` filters zero-hit groups and renders `<EmptyState data-testid="search-empty" />` with `"No matching results"` and the escaped query. | Updated `TC-SEC-113` step 5 to assert `search-empty` is visible and contains `"No matching results"` and the escaped XSS payload, with 0 `<script>` and `<img>` elements. |
| E2E (`e2e/tests/anonymous-feedback.spec.ts`) | `TC-ANON-002` used the shared seeded manager account and assumed its active recruit count stayed below 3, causing flakiness after `users.spec.ts` (`TC-USR-001`) or repeated runs assigned additional recruits to that manager. | Isolated `TC-ANON-002` by creating a dedicated manager with 1 assigned recruit (cleaned up in `finally`), matching `TC-ANON-003` isolation. |
