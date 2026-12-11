# Test cases

Covers health, authentication, the shared security foundation and the role-aware app shell. Feature test cases (TC-TASK, TC-ISS, ...) are added with their features.

| ID | Feature | Title | Role | Preconditions | Steps | Test data | Expected result | Priority | Type | Automated | Spec file |
| -- | ------- | ----- | ---- | ------------- | ----- | --------- | --------------- | -------- | ---- | --------- | --------- |
| TC-SMOKE-001 | Auth | Anonymous visitor is sent to the login page | Anonymous | Backend + frontend running | Open `/dashboard` | — | Redirected to `/login?next=%2Fdashboard`; login form visible | P0 | E2E | yes | `e2e/tests/smoke.spec.ts` |
| TC-SMOKE-002 | Health | Health endpoint is public | Anonymous | Backend running | `GET /api/health` without credentials | — | `200`, body `{"status":"UP"}` | P0 | API | yes | `e2e/tests/smoke.spec.ts`, `HealthControllerTest` |
| TC-SMOKE-003 | Security | Protected endpoint rejects anonymous requests | Anonymous | Backend running | `GET /api/v1/auth/me` without credentials | — | `401`, `application/problem+json` | P0 | API | yes | `e2e/tests/smoke.spec.ts`, `AuthControllerTest` |
| TC-SMOKE-004 | Auth | Recruit logs in, sees recruit navigation and signs out | RECRUIT | Seeded accounts | Log in, check nav, sign out | `recruit@onboarding.local` | Dashboard with API status `UP`; no Reports/Users links; sign out returns to `/login` | P0 | E2E | yes | `e2e/tests/smoke.spec.ts` |
| TC-SMOKE-005 | Auth | Manager sees manager navigation | MANAGER | Seeded accounts | Log in | `manager@onboarding.local` | Reports and Users links visible | P0 | E2E | yes | `e2e/tests/smoke.spec.ts` |
| TC-SMOKE-006 | Accessibility | Login page has no serious/critical axe violations | Anonymous | Backend + frontend running | Open `/login`, run axe | — | No serious or critical violations | P1 | E2E | yes | `e2e/tests/smoke.spec.ts` |
| TC-AUTH-001 | Auth | Seeded accounts log in (case-insensitive email) | All | Seeded accounts | `POST /api/v1/auth/login` | dev password | `200` with tokens, `expiresIn=3600`, profile without `passwordHash` | P0 | Integration | yes | `AuthControllerTest` |
| TC-AUTH-002 | Auth | Wrong password, unknown email or inactive user | Anonymous | — | `POST /api/v1/auth/login` | — | `401` problem+json, same message for all cases | P0 | Integration | yes | `AuthControllerTest` |
| TC-AUTH-003 | Auth | Signup creates an active recruit | Anonymous | — | `POST /api/v1/auth/signup` | unique email | `201`, role `RECRUIT`, `mustChangePassword=false` | P0 | Integration | yes | `AuthControllerTest` |
| TC-AUTH-004 | Auth | Signup rejects duplicate email and weak passwords | Anonymous | — | `POST /api/v1/auth/signup` | `short1`, `onlyletterslong`, `1234567890123` | `409` duplicate; `400` with `errors[].field=password` | P0 | Integration | yes | `AuthControllerTest` |
| TC-AUTH-005 | Auth | Refresh rotates the token; replay revokes all sessions | Any | Signed-up user | Refresh twice with the first token | — | First `200`; replay `401`; newer token also `401` | P0 | Integration | yes | `AuthControllerTest` |
| TC-AUTH-006 | Auth | Logout revokes the refresh token | Any | Signed-up user | `POST /logout` then `/refresh` | — | `204`, then `401` | P0 | Integration | yes | `AuthControllerTest` |
| TC-AUTH-007 | Auth | Update own name; change password | Any | Signed-up user | `PUT /me`, `POST /password/change` | — | Only `fullName` changes; wrong current password `400`; new password works | P0 | Integration | yes | `AuthControllerTest` |
| TC-AUTH-008 | Auth | Forgot/reset password | Anonymous | Signed-up user | `POST /password/forgot`, `POST /password/reset` | — | Always `202`; link sent only for active users; token single-use, expires, older tokens invalidated | P0 | Integration | yes | `PasswordResetFlowTest` |
| TC-AUTH-009 | Auth | Login form validates and redirects back | Anonymous | MSW | Submit empty/invalid, then valid | — | Errors under fields; redirect to `next` | P0 | Unit | yes | `frontend/src/app/login/page.test.tsx` |
| TC-AUTH-010 | Auth | Client refreshes once on 401, logs out if refresh fails | Any | MSW | Expired access token | — | One refresh + retry; on failure session cleared | P0 | Unit | yes | `frontend/src/lib/api/client.test.ts` |
| TC-SEC-001 | Security | Missing, expired, tampered or unknown-subject token | — | — | `GET /api/v1/auth/me` | — | `401` problem+json | P0 | Integration | yes | `AuthControllerTest` |
| TC-SEC-002 | Security | Unknown role is forbidden | GUEST | Mock user | `GET /api/v1/auth/me` | — | `403`, problem+json | P0 | Integration | yes | `AuthControllerTest` |
| TC-SEC-003 | Security | Deactivated user's token stops working | RECRUIT | Signed-up then deactivated | `GET /me`, `/refresh` | — | `401` | P0 | Integration | yes | `AuthControllerTest` |
| TC-SEC-004 | Security | Ownership scope (own / team / all) | All | Seeded + unassigned users | `AccessScopeService` checks | — | Out-of-scope records raise `ResourceNotFoundException` (404) | P0 | Integration | yes | `AccessScopeServiceTest` |
| TC-SEC-005 | Security | Manager/admin pages hidden from recruits | RECRUIT | MSW | Render `/reports` | — | Access denied message, no nav link | P0 | Unit | yes | `frontend/src/components/auth/guards.test.tsx` |
| TC-DB-001 | Database | Flyway migrations run on H2 and seed accounts | — | App context | Start app | — | V2 applied; 3 seeded users with BCrypt hashes, recruit assigned to manager | P0 | Integration | yes | `FlywayMigrationTest` |
| TC-UI-001 | Shell | Status card shows error + retry when API fails | RECRUIT | MSW returns 503 | Render dashboard | — | `Unavailable` badge and Retry button | P1 | Unit | yes | `frontend/src/app/dashboard/page.test.tsx` |
| TC-API-001 | Contract | Runtime API matches `docs/openapi.yaml` | ADMIN | App context | Fetch `/v3/api-docs` | — | Same set of operations as contract | P0 | Integration | yes | `OpenApiContractTest` |
| TC-UI-002 | Shell | Layout works on a phone viewport | Anonymous | Backend + frontend running | Open `/login` on Pixel 7 | — | Shell readable, no horizontal scroll | P2 | E2E | yes (`mobile-chrome` project) | `e2e/tests/smoke.spec.ts` |
