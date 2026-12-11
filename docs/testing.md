# Testing strategy

| Layer | Tool | Where | Command | CI |
| ----- | ---- | ----- | ------- | -- |
| Backend unit/integration | JUnit 5, MockMvc, Spring Security Test, H2 | `backend/src/test` | `./mvnw verify` | Every PR |
| Backend coverage | JaCoCo (≥ 80% line + branch) | `backend/target/site/jacoco` | `./mvnw verify` | Every PR |
| API contract | `OpenApiContractTest` (springdoc vs `docs/openapi.yaml`) | `backend/src/test/.../contract` | `./mvnw verify` | Every PR |
| Frontend unit | Vitest + React Testing Library + MSW | `frontend/src/**/*.test.tsx` | `npm test` | Every PR |
| Frontend static | ESLint, Prettier, `tsc` | `frontend/` | `npm run lint`, `npm run format:check`, `npm run typecheck` | Every PR |
| E2E smoke | Playwright + axe-core | `e2e/tests` | `npm run test:smoke -- --project=chromium` | Every PR |
| Load | k6 | `load/` | `k6 run load/smoke.js` | Manual (later nightly) |
| Secrets | gitleaks | repo | `gitleaks detect --no-banner` | Every PR |

## Rules
- Every PR includes relevant tests; never skip or delete a failing test to get green.
- Security tests per endpoint: no credentials → 401, wrong role → 403, right role → 200.
- Playwright: select by `data-testid` or role + name, no fixed waits, test names start with the test case ID, tag `@smoke`/`@regression`.
- Test cases: [`testing/test-cases.md`](./testing/test-cases.md). Manual flow: [`testing/manual-test-flow.md`](./testing/manual-test-flow.md). Run reports: [`reports/`](./reports/).
- Feature test levels and per-feature case counts: [`test-plan.md`](./test-plan.md).
