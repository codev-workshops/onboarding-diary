# AGENTS.md — Onboarding Diary

Rules for every human and AI contributor. Read before changing anything.

## Branches and PRs
- Branch names must start with `gss-` (e.g. `gss-auth-login`), created from `gss-submission`.
- PRs target `gss-submission`. It is protected: merge only through a PR with green CI.
- Keep changes small and scoped — one feature or fix per PR.
- Every PR must include relevant tests (unit, integration and/or Playwright).
- Before opening a PR, run formatting, lint, tests, coverage and builds locally (see `docs/local-setup.md`).

## Secrets
- Never commit secrets, tokens, passwords or real `.env` files.
- Add every new setting to `.env.example` with a safe placeholder value.

## Stack
- Backend (`backend/`): Java 21, Spring Boot 4.1, Maven wrapper (`./mvnw`), H2, Flyway.
  - Schema changes only via new versioned Flyway scripts in `src/main/resources/db/migration` (`V<n>__<desc>.sql`); never edit an applied script.
  - Return DTOs/records, never JPA entities. Errors use `application/problem+json`.
  - Coverage gate: 80% line and branch (JaCoCo, enforced by `./mvnw verify`/`package`).
- Frontend (`frontend/`): Node 26, TypeScript, Next.js App Router, Tailwind, TanStack Query, React Hook Form + Zod, MSW, Vitest + React Testing Library.
  - Use only shared styles (`src/styles/theme.css` tokens) and shared components (`src/components/ui`, `src/components/layout`). No ad-hoc colours or one-off components.
  - Call the API only through the typed client in `src/lib/api` generated from `docs/openapi.yaml` (`npm run generate:api`).
- E2E (`e2e/`): Playwright. Select by `data-testid` or role + name; no fixed waits; name tests with their test case ID.
- Load (`load/`): k6 scripts with checks and thresholds (p95 < 500 ms, < 1% errors).

## API rules
- Every API endpoint requires login and a role check (`@PreAuthorize` with `RoleExpressions`). The only public endpoints are
  `GET /api/health`, `GET /actuator/health`, `POST /api/v1/auth/login`, `POST /api/v1/auth/signup`,
  `POST /api/v1/auth/refresh`, `POST /api/v1/auth/password/forgot` and `POST /api/v1/auth/password/reset`.
- Reuse the shared foundation: `com.codev.diary.common` (`AuditableEntity`, `PageResponse`, exceptions handled by
  `GlobalExceptionHandler`), `com.codev.diary.security` (`@CurrentUser AuthenticatedUser`, `AccessScopeService`) and
  `com.codev.diary.users` (`User`, `UserRepository`).
- Update `docs/api-spec.md` and `docs/openapi.yaml` before changing API code; the backend contract test fails if they drift.

## Scope
- Auth and the shared foundation (backend `common`/`security`/`users`, frontend auth context, guards, `src/components/ui`,
  `AppShell`, modular MSW handlers in `src/mocks/handlers/`) are in place. Feature PRs add their own package/pages and
  `src/mocks/handlers/<feature>.ts`; they do not re-implement shared pieces.
- Preserve existing workflows (e.g. `.github/workflows/delete-stale-branches.yml`) unless intentionally replaced in a dedicated PR.
