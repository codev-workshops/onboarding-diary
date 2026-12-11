# Local setup

## Prerequisites

| Tool | Version | Check | Expected |
| ---- | ------- | ----- | -------- |
| Java (Temurin) | 21 | `java -version` | `openjdk version "21..."` |
| Node.js | 26 (see `.nvmrc`) | `node -v` | `v26.x` |
| npm | bundled with Node 26 | `npm -v` | `11.x` or newer |
| k6 (optional) | ≥ 1.0 | `k6 version` | `k6 v1.x`/`v2.x` |
| gitleaks (optional) | 8.30+ | `gitleaks version` | `8.30.x` |

Maven is not needed — use the wrapper `./mvnw`. Defaults work without any configuration. To override settings, copy
`.env.example` to `.env` and export it in the shell that starts each app (Spring Boot and Next.js do not read the root
`.env` themselves):

```bash
set -a; . ../.env; set +a   # run inside backend/, frontend/ or e2e/ before starting
```

```bash
git clone https://github.com/codev-workshops/onboarding-diary.git
cd onboarding-diary
nvm use            # picks Node 26 from .nvmrc
```

## 1. Backend (port 8080)

```bash
cd backend
./mvnw test        # unit + integration + contract tests and the 80% coverage gate
./mvnw package     # builds target/onboarding-diary-backend-0.0.1-SNAPSHOT.jar
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Expected:
- `./mvnw test` → `Tests run: 58, Failures: 0, Errors: 0`, `All coverage checks have been met.`, `BUILD SUCCESS`.
- `./mvnw package` → `BUILD SUCCESS`; coverage report at `backend/target/site/jacoco/index.html`.
- `spring-boot:run` logs `Successfully applied 3 migrations to schema "PUBLIC", now at version v2.1` (Flyway on H2) and
  `Tomcat started on port 8080`.

Verify (in another terminal):

```bash
curl -i http://localhost:8080/api/health
# HTTP/1.1 200
# {"status":"UP"}

curl -i http://localhost:8080/api/v1/auth/me
# HTTP/1.1 401
# Content-Type: application/problem+json
# {"detail":"Authentication is required.","instance":"/api/v1/auth/me","status":401,"title":"Unauthorized"}

curl -s -X POST http://localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"recruit@onboarding.local","password":"<dev password>"}'
# {"accessToken":"eyJ…","refreshToken":"…","tokenType":"Bearer","expiresIn":3600,"user":{"role":"RECRUIT",…}}
```

### Dev accounts

The `dev` profile (used above, by tests and by CI) applies `db/dev/V2_1__dev_seed_accounts.sql`, which seeds three active
accounts (BCrypt hashes only). Without the profile no accounts are seeded, `JWT_SECRET` is required, and reset links are
never logged. Never enable `dev` in a shared environment.

| Email | Role | Notes |
| ----- | ---- | ----- |
| `admin@onboarding.local` | `ADMIN` | Sees everything |
| `manager@onboarding.local` | `MANAGER` | Manager of the recruit below |
| `recruit@onboarding.local` | `RECRUIT` | Assigned to the manager |

The dev password for all three is `Password` followed by `123` (no space). Anyone can also self-register a `RECRUIT`
at `/signup`. With the `dev` profile, forgot-password links are written to the backend log (`Password reset link for user …`)
instead of being emailed.

Auth settings (`.env.example`): `JWT_SECRET` (≥ 32 bytes; required outside the `dev` profile, which has a local-only placeholder), `JWT_TTL_MINUTES`
(60), `REFRESH_TOKEN_TTL_DAYS` (7), `RESET_TOKEN_TTL_MINUTES` (30).

## 2. Frontend (port 3000)

```bash
cd frontend
npm ci
npm run format:check   # All matched files use Prettier code style!
npm run lint           # no output = no problems
npm run typecheck      # exits 0
npm test               # Test Files 13 passed (13), Tests 62 passed (62)
npm run build          # ✓ Compiled successfully … Route (app) ┌ ○ / ├ ○ /dashboard … └ ○ /users
npm run dev            # http://localhost:3000
```

Open http://localhost:3000 → redirected to `/login`. Sign in with a [dev account](#dev-accounts) → `/dashboard` with the
role-aware navigation and an **API status** card showing `UP` (requests to `/api/*` are rewritten to `BACKEND_URL`, default `http://localhost:8080`). The rewrite is
fixed when `npm run build` (or `npm run dev`) starts, so rebuild after changing `BACKEND_URL`; setting it only for
`npm run start` has no effect.

Without a backend, run against MSW mocks instead:

```bash
NEXT_PUBLIC_API_MOCKING=enabled npm run dev
```

The mocks accept the same dev accounts and password (handlers in `src/mocks/handlers/<feature>.ts`).

After changing `docs/openapi.yaml`, regenerate the typed client: `npm run generate:api`.

## 3. E2E smoke (Playwright)

```bash
cd e2e
npm ci
npx playwright install --with-deps chromium     # add firefox webkit for the other projects
npm run test:smoke -- --project=chromium
```

Playwright reuses a backend/frontend that is already running on 8080/3000; otherwise it starts both itself
(backend via `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`, frontend via `npm run build && npm run start`).

Expected: `6 passed` (TC-SMOKE-001 … TC-SMOKE-006). HTML report: `npx playwright show-report`.

## 4. Load scripts (k6, optional)

With the backend running:

```bash
k6 run load/smoke.js        # 1 VU, 30 s
```

Expected: all checks `✓`, thresholds `✓ 'p(95)<500'`, `✓ 'rate<0.01'`. `load/load.js` (50 VUs) and `load/stress.js`
(up to 200 VUs) are for manual runs; H2 numbers are only a guide.

## 5. Repository checks

```bash
./scripts/check-repo.sh                 # every line "ok", exit 0
gitleaks dir . --no-banner --redact     # run from a clean checkout (no node_modules): "no leaks found"
```

## Troubleshooting
- `release version 21 not supported` → `JAVA_HOME` points at an older JDK; point it at Java 21.
- Port in use → stop the other process or set `SERVER_PORT` / `PORT`, and `BACKEND_URL` / `FRONTEND_URL` accordingly.
- API status shows `Unavailable` → backend not running on `BACKEND_URL`; start it and click **Retry**.
