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
./mvnw spring-boot:run
```

Expected:
- `./mvnw test` → `Tests run: 17, Failures: 0, Errors: 0`, `All coverage checks have been met.`, `BUILD SUCCESS`.
- `./mvnw package` → `BUILD SUCCESS`; coverage report at `backend/target/site/jacoco/index.html`.
- `spring-boot:run` logs `Successfully applied 1 migration to schema "PUBLIC", now at version v1` (Flyway on H2) and
  `Tomcat started on port 8080`.

Verify (in another terminal):

```bash
curl -i http://localhost:8080/api/health
# HTTP/1.1 200
# {"status":"UP"}

curl -i http://localhost:8080/api/ping
# HTTP/1.1 401
# Content-Type: application/problem+json
# {"detail":"Authentication is required.","instance":"/api/ping","status":401,"title":"Unauthorized"}
```

## 2. Frontend (port 3000)

```bash
cd frontend
npm ci
npm run format:check   # All matched files use Prettier code style!
npm run lint           # no output = no problems
npm run typecheck      # exits 0
npm test               # Test Files 3 passed (3), Tests 7 passed (7)
npm run build          # ✓ Compiled successfully … Route (app) ┌ ○ /
npm run dev            # http://localhost:3000
```

Open http://localhost:3000 → header "Onboarding Diary", heading "Welcome to Onboarding Diary" and an **API status** card
showing `UP` (requests to `/api/*` are rewritten to `BACKEND_URL`, default `http://localhost:8080`). The rewrite is
fixed when `npm run build` (or `npm run dev`) starts, so rebuild after changing `BACKEND_URL`; setting it only for
`npm run start` has no effect.

Without a backend, run against MSW mocks instead:

```bash
NEXT_PUBLIC_API_MOCKING=enabled npm run dev
```

After changing `docs/openapi.yaml`, regenerate the typed client: `npm run generate:api`.

## 3. E2E smoke (Playwright)

```bash
cd e2e
npm ci
npx playwright install --with-deps chromium     # add firefox webkit for the other projects
npm run test:smoke -- --project=chromium
```

Playwright reuses a backend/frontend that is already running on 8080/3000; otherwise it starts both itself
(backend via `./mvnw spring-boot:run`, frontend via `npm run build && npm run start`).

Expected: `4 passed` (TC-SMOKE-001 … TC-SMOKE-004). HTML report: `npx playwright show-report`.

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
