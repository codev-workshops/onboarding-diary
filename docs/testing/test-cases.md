# Test cases

Bootstrap covers only health, security scaffolding and the placeholder shell. Feature test cases (TC-AUTH, TC-TASK, TC-ISS, ...) are added with their features.

| ID | Feature | Title | Role | Preconditions | Steps | Test data | Expected result | Priority | Type | Automated | Spec file |
| -- | ------- | ----- | ---- | ------------- | ----- | --------- | --------------- | -------- | ---- | --------- | --------- |
| TC-SMOKE-001 | Shell | App shell renders and shows live backend health | Anonymous | Backend + frontend running | Open `/` | — | Header, title, H1 and API status card visible; status badge shows `UP` | P0 | E2E | yes | `e2e/tests/smoke.spec.ts` |
| TC-SMOKE-002 | Health | Health endpoint is public | Anonymous | Backend running | `GET /api/health` without credentials | — | `200`, body `{"status":"UP"}` | P0 | API | yes | `e2e/tests/smoke.spec.ts`, `HealthControllerTest` |
| TC-SMOKE-003 | Security | Protected endpoint rejects anonymous requests | Anonymous | Backend running | `GET /api/ping` without credentials | — | `401`, `application/problem+json` | P0 | API | yes | `e2e/tests/smoke.spec.ts`, `PingControllerTest` |
| TC-SMOKE-004 | Accessibility | Home page has no serious/critical axe violations | Anonymous | Backend + frontend running | Open `/`, run axe | — | No serious or critical violations | P1 | E2E | yes | `e2e/tests/smoke.spec.ts` |
| TC-SEC-001 | Security | Any role can call `/api/ping` | RECRUIT | Mock user | `GET /api/ping` | user `rita` | `200`, `user=rita` | P0 | Integration | yes | `PingControllerTest` |
| TC-SEC-002 | Security | Unknown role is forbidden | GUEST | Mock user | `GET /api/ping` | — | `403`, problem+json | P0 | Integration | yes | `PingControllerTest` |
| TC-SEC-003 | Security | Manager cannot call admin endpoint | MANAGER | Mock user | `GET /api/admin/ping` | — | `403` | P0 | Integration | yes | `PingControllerTest` |
| TC-SEC-004 | Security | Admin can call admin endpoint | ADMIN | Mock user | `GET /api/admin/ping` | user `ada` | `200` | P0 | Integration | yes | `PingControllerTest` |
| TC-DB-001 | Database | Flyway baseline runs on H2 | — | App context | Start app | — | V1 applied; `app_metadata` has `schema.baseline=1` | P0 | Integration | yes | `FlywayMigrationTest` |
| TC-API-001 | Contract | Runtime API matches `docs/openapi.yaml` | ADMIN | App context | Fetch `/v3/api-docs` | — | Same set of operations as contract | P0 | Integration | yes | `OpenApiContractTest` |
| TC-UI-001 | Shell | Status card shows error + retry when API fails | Anonymous | MSW returns 503 | Render home | — | `Unavailable` badge and Retry button | P1 | Unit | yes | `frontend/src/app/page.test.tsx` |
| TC-UI-002 | Shell | Layout works on a phone viewport | Anonymous | Backend + frontend running | Open `/` on Pixel 7 | — | Shell readable, no horizontal scroll | P2 | E2E | yes (`mobile-chrome` project) | `e2e/tests/smoke.spec.ts` |
