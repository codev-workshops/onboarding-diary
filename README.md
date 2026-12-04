# Onboarding Diary

A web application for new recruits to document their onboarding journey (tasks, issues, feedback, and notes), for managers to follow and assign their recruits' work, and for admins to manage users, reference data and reports. V2 adds email, two-factor sign-in, account recovery, task links, a Task Board and Dashboard system counters.

| Layer | Stack |
|---|---|
| Backend | Java 17, Spring Boot 3.4, Spring Security (JWT), Spring Data JPA, Liquibase (YAML) |
| Frontend | React 18, TypeScript, Vite 6, MUI 6, React Query |
| Database | H2 (file, `dev` profile) by default; PostgreSQL and MariaDB supported |

Specs live in [`doc/`](doc): [Requirements](doc/REQUIREMENTS.md), [Architecture](doc/ARCHITECTURE.md), [UX](doc/UX.md) (clickable prototypes: [V1](doc/ux-prototype.html), [V2](doc/ux-v2-prototype.html)), [Project Plan](doc/PROJECT_PLAN.md), [QA Report](doc/QA_REPORT.md), [Operations Runbook](doc/OPERATIONS.md), [V2 Release Notes](doc/RELEASE_NOTES_V2.md), and the original [requirements PDF](doc/reference/Onboarding_Diary_App_Requirements.pdf).

## Prerequisites

- JDK 17+ (Maven is bundled via `./mvnw`)
- Node.js 20+ and npm

No database server is needed for local development.

## Run locally

```bash
# 1. Backend (http://localhost:8080) - dev profile, file-based H2 in backend/data/
cd backend
./mvnw spring-boot:run

# 2. Frontend (http://localhost:5173) - proxies /api to the backend
cd frontend
npm install
npm run dev
```

Open http://localhost:5173 and sign in with the bootstrap Admin:

| Email | Password |
|---|---|
| `admin@onboardingdiary.local` | `Admin123!` |

The bootstrap Admin is created only when no active Admin exists. New sign-ups get the `PENDING` role until an Admin assigns a role, department, and (for Recruits) a manager under **Manage Users**.

To reset local data, stop the backend and delete `backend/data/`.

### Useful URLs (backend running)

| URL | Purpose |
|---|---|
| http://localhost:8080/swagger-ui.html | Swagger UI |
| http://localhost:8080/v3/api-docs | OpenAPI JSON |
| http://localhost:8080/actuator/health | Health check |
| http://localhost:8080/h2-console | H2 console, only when `APP_H2_CONSOLE_ENABLED=true` (JDBC URL `jdbc:h2:file:./data/onboarding-diary`, user `sa`, empty password) |

## Configuration

| Variable | Default (`dev`) | Notes |
|---|---|---|
| `APP_JWT_SECRET` | dev-only secret | **Required** outside `dev`; at least 32 characters |
| `APP_JWT_EXPIRATION_MS` | `86400000` (24 h) | |
| `APP_BOOTSTRAP_ADMIN_EMAIL` | `admin@onboardingdiary.local` | Set outside `dev` for the first start; without it no Admin is created (a warning is logged) |
| `APP_BOOTSTRAP_ADMIN_PASSWORD` | `Admin123!` | Same as above |
| `APP_BOOTSTRAP_ADMIN_NAME` | `System Admin` | |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated |
| `APP_H2_CONSOLE_ENABLED` | `false` | `dev` profile only |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` or `3306` / `onboarding_diary` | `postgres` / `mariadb` profiles |
| `DB_USERNAME` / `DB_PASSWORD` | none | **Required** for `postgres` / `mariadb` profiles |
| `APP_BUSINESS_TIME_ZONE` | `UTC` | IANA zone used for date-only rules; invalid IDs stop startup |
| `APP_PUBLIC_BASE_URL` | empty | Absolute `http(s)` URL used in email links; required when SMTP is configured |
| `APP_CLEANUP_INTERVAL` | `PT15M` | Expired-data purge interval (ISO-8601, minimum `PT1M`); also runs at startup |
| `APP_MAIL_HOST` | empty | SMTP host; empty means email is not configured |
| `APP_MAIL_SECURITY` | `STARTTLS` | `NONE`, `SSL` or `STARTTLS` |
| `APP_MAIL_PORT` | `25` / `465` / `587` | Derived from `APP_MAIL_SECURITY` when unset |
| `APP_MAIL_USERNAME` / `APP_MAIL_PASSWORD` | empty | Required when SMTP is configured; the password is never logged or returned |
| `APP_MAIL_FROM_ADDRESS` / `APP_MAIL_FROM_NAME` | empty / `Onboarding Diary` | Sender address is required when SMTP is configured |
| `APP_MAIL_HEALTH_CHECK_INTERVAL` | `PT15M` | SMTP connectivity check interval (minimum `PT1M`); also runs at startup |
| `APP_SECURITY_SIGNUP_ALLOWED_EMAIL_DOMAINS` | empty (all domains) | Comma-separated exact domains for sign-up, e.g. `acme.io,acme.com`; subdomains are not included |
| `APP_SECURITY_EMAIL_VERIFICATION_ENABLED` | `false` | New sign-ups must verify their email within 24 hours before an Admin can assign a role; requires SMTP. Existing accounts are unaffected |
| `APP_SECURITY_TOTP_POLICY_ADMIN` / `_MANAGER` / `_RECRUIT` | `OPTIONAL` | Two-factor policy per role: `NOT_AVAILABLE`, `OPTIONAL` or `MANDATORY` |
| `APP_SECURITY_TOTP_ISSUER` | `Onboarding-Diary` | Name shown in authenticator apps |
| `APP_SECURITY_TOTP_ENCRYPTION_KEY` | dev-only key | **Required** outside `dev`/`test`; Base64 of 32 random bytes (`openssl rand -base64 32`). Changing it invalidates existing enrollments |
| `APP_SECURITY_TOTP_RESET_EMAIL` | empty | Emergency reset: removes this user's two-factor at startup and signs them out; unset it afterwards |

### PostgreSQL or MariaDB

Liquibase creates the schema on startup. Select the database with a Spring profile:

```bash
cd backend
./mvnw -q package -DskipTests

# Replace every <...> value; never reuse the example or dev defaults on a reachable server.
export APP_JWT_SECRET="$(openssl rand -base64 48)"
export APP_SECURITY_TOTP_ENCRYPTION_KEY="$(openssl rand -base64 32)"   # keep it: changing it breaks enrollments
export APP_BOOTSTRAP_ADMIN_EMAIL='<admin-email>'
export APP_BOOTSTRAP_ADMIN_PASSWORD='<strong-unique-password>'
export DB_USERNAME='<db-user>' DB_PASSWORD='<db-password>'

java -jar target/onboarding-diary-backend-*.jar --spring.profiles.active=postgres   # or mariadb
```

Throwaway databases for local testing (bound to `127.0.0.1` only):

```bash
docker run -d --rm --name od-pg -e POSTGRES_USER=od -e POSTGRES_PASSWORD=secret -e POSTGRES_DB=onboarding_diary -p 127.0.0.1:5432:5432 postgres:16
docker run -d --rm --name od-maria -e MARIADB_ROOT_PASSWORD=secret -e MARIADB_USER=od -e MARIADB_PASSWORD=secret -e MARIADB_DATABASE=onboarding_diary -p 127.0.0.1:3306:3306 mariadb:11
```

## Tests

```bash
# Backend: JUnit 5 + MockMvc + in-memory H2; JaCoCo report at backend/target/site/jacoco/index.html
cd backend
./mvnw verify

# Frontend: Vitest + Testing Library, type check + production build
cd frontend
npm test
npm run test:coverage   # report at frontend/coverage/index.html
npm run build
```

To run the backend suite against a real PostgreSQL or MariaDB instance (use an empty database: the bootstrap Admin is only created when none exists):

```bash
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/onboarding_diary \
SPRING_DATASOURCE_DRIVER_CLASS_NAME=org.postgresql.Driver \
SPRING_DATASOURCE_USERNAME=od SPRING_DATASOURCE_PASSWORD=secret \
./mvnw test
# MariaDB: jdbc:mariadb://localhost:3306/onboarding_diary with org.mariadb.jdbc.Driver
```

The upgrade-path migration tests run in a scratch schema (PostgreSQL) or scratch database (MariaDB). On MariaDB they are skipped unless the test user may create databases named `od_mig…`, e.g. ``GRANT ALL ON `od_mig%`.* TO 'od'@'%';``.

## Project layout

```
backend/   Spring Boot API (controller, service, repository, domain, dto, mapper, export, security, exception, config)
           Liquibase changelogs: src/main/resources/db/changelog/
frontend/  React app (src/api, src/auth, src/components, src/features/<area>)
doc/       Requirements, architecture, UX, project plan, QA report
```
