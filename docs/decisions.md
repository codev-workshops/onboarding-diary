# Decisions (ADR log)

| #   | Decision | Why |
| --- | -------- | --- |
| 1 | Monorepo: `backend/`, `frontend/`, `e2e/`, `load/`, `docs/`. | One PR can change API, UI and tests together. |
| 2 | Spring Boot **4.1.3**, Java 21, Maven wrapper. | Requested; 4.1.3 is available on Maven Central (no substitution needed). |
| 3 | Boot 4 module starters: `spring-boot-starter-webmvc` (Boot 4 name of `-web`) and `spring-boot-starter-flyway` (brings `flyway-core`). | Boot 4 split auto-configuration into modules; the old names no longer auto-configure everything. |
| 4 | H2 in-memory + Flyway; Hibernate `ddl-auto=validate`. | Schema is versioned and reviewed; zero-install local DB. |
| 5 | Stateless security scaffold: everything except health requires authentication; method security with `RoleExpressions`; no login/JWT yet. | Login/user provisioning is next-session work; no token library added until then. |
| 6 | Errors as `ProblemDetail` (`application/problem+json`), including 401/403 from the security layer. | One error shape for the UI. |
| 7 | Contract-first API: `docs/openapi.yaml` → generated TS types (`openapi-typescript` + `openapi-fetch`); backend contract test compares runtime springdoc output with the file. | Keeps UI, docs and API in sync. |
| 8 | JaCoCo 80% line + branch gate on `verify`/`package`. | Team quality gate. |
| 9 | Next.js 16 App Router, React 19, Tailwind 4 tokens in `src/styles/theme.css`, shared UI in `src/components/ui`. | Consistent styling; no ad-hoc CSS. |
| 10 | TanStack Query for server state, React Hook Form + Zod for forms, MSW 3 for mocks (browser opt-in via `NEXT_PUBLIC_API_MOCKING=enabled`, always on in Vitest). | UI can be built and tested without the backend. |
| 11 | Vitest + React Testing Library (not Jest). | Native ESM/TS, fast; recommended by the Next.js docs. |
| 12 | Playwright projects: Chromium, Firefox, WebKit, Pixel 7. PR CI runs `@smoke` on Chromium only. | Bootstrap has no regression suite yet; full cross-browser run belongs in the nightly job once features exist. |
| 13 | k6 scripts only (smoke/load/stress), not run in CI. | Requested for bootstrap; health-only traffic until features exist. |
| 14 | Node 26 enforced via `engines` and `.nvmrc`. | Requested runtime. |
