# Onboarding Diary — Recruit Onboarding Tracker

A full-stack web application for new recruits to document their onboarding journey (tasks, issues, feedback, and private/shared notes), for managers to assign work, run checklists, and track team progress, and for admins to manage users, reference data, security policies, and organisation-wide reports.

## What's Included (Original Brief vs V2 & V3 Extensions)

| Area | Original Brief (V1) | V2 Extensions | V3 Extensions |
|---|---|---|---|
| **Authentication & Security** | Email/password sign-up (`PENDING` approval), JWT sessions, role-based access (`RECRUIT`, `MANAGER`, `ADMIN`) | Allowed email domain allowlist, email verification (24h TTL), password reset & temporary passwords, per-role TOTP 2FA, User Account Detail (`/admin/users/:id`), SMTP health monitor & Admin notifications | System-set `recruit_since` date captured on first activation with department + manager |
| **Tasks & Work Management** | Recruit-created tasks with category, priority, status (`DRAFT`, `TODO`, `IN_PROGRESS`, `COMPLETED`) | Manager-assigned tasks, Task ↔ Issue links with `BLOCKED` status, comments, Manager acknowledge & close, audit change history, due dates, estimates & time tracking, Kanban Task Board | Tags on Tasks & Issues, multi-tag Any/All filtering across Tasks, Board, Issues & Notes, reusable department Onboarding Checklists (`AUTO` / `MANUAL`) with progress tracking |
| **Discovery & Search** | Per-log text, status, category, and date filters | Overdue filter on Task Log & Board, Admin department filter | Global Search (`/search`) across Tasks, Issues, Feedback & Notes with tag filters, Dashboard Tag Cloud |
| **Dashboard & Analytics** | Role-scoped KPI cards, priority/severity pie charts, recent entries | Admin System row (mail warning, pending accounts, email verification, unacknowledged notifications), Blocked & Overdue KPI cards | Blocked Tasks by Priority pie chart, Checklist progress cards, Tasks by Category stacked bar, Overdue by Days histogram, dual-series Task Trend (created vs. completed) & Issue Trend (published vs. resolved) line charts with dedicated date filter (default rolling Last 12 Months + All Time + custom range) and accessible View as Table |
| **Reporting & Export** | CSV exports for Tasks, Issues, Feedback, Notes | Due Date, Estimate, and Time Spent columns in Task CSV | Recruit Progress Summary (`/reports/progress/:recruitId`) with pie charts for Tasks by Priority, Open Issues by Severity, Issues by Status, Resolved Issues by Resolution Time, and Feedback by Type plus dedicated A4 browser print-to-PDF layout; Team / Manager Rollup, Open Blockers & High-Severity Issues, Feedback Themes Summary, plus CSV exports for all four management reports |
| **Reference Data & Platform** | Seeded departments and task categories, H2/PostgreSQL/MariaDB via Liquibase | Admin-managed Departments & Task Categories, business time zone, expired-data purge job | Liquibase migrations `020`–`024` (event timestamps, `recruit_since`, task/issue tags, checklists & checklist runs), permanent Playwright E2E + print-to-PDF test suite |

## Technology Stack

| Layer | Stack |
|---|---|
| Backend | Java 17, Spring Boot 3.4, Spring Security (JWT), Spring Data JPA, Liquibase (YAML) |
| Frontend | React 18, TypeScript, Vite 6, MUI 6, React Query |
| Testing | JUnit 5 + MockMvc (H2, PostgreSQL, MariaDB), Vitest + Testing Library, Playwright (Chromium E2E & A4 print-to-PDF) |
| Database | H2 (file, `dev` profile) by default; PostgreSQL 16 and MariaDB 11 supported |

## Prerequisites

- JDK 17+ (Maven is bundled via `./mvnw`)
- Node.js 20+ and npm

No external database server is needed for local development.

## Quick Start (Run Locally)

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

The bootstrap Admin is created only when no active Admin exists. New sign-ups receive the `PENDING` role until an Admin assigns a role, department, and (for Recruits) a manager under **Manage Users**.

To populate a local or demo environment with sample departments, Admins, Managers, Recruits, checklists, tasks, issues, feedback, and notes (idempotent — safe to re-run):

```bash
python3 scripts/seed-demo-data.py
```

To reset local data, stop the backend and delete `backend/data/`.

### Useful URLs (Backend Running)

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
| `APP_BUSINESS_TIME_ZONE` | `UTC` | IANA zone used for date-only rules and period bucketing; invalid IDs stop startup |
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

### PostgreSQL or MariaDB Deployment

Liquibase creates and migrates the schema automatically on startup. Select the database with a Spring profile:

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

> **Edge / Reverse Proxy Note:** Deploy the application behind a TLS-terminating reverse proxy (e.g. Nginx, Caddy, or ALB) that forwards `X-Forwarded-Proto` / `X-Forwarded-Host`, terminates HTTPS, and serves the static Vite production bundle (`frontend/dist/`) while proxying `/api/*` to the Spring Boot backend. See [`doc/OPERATIONS.md`](doc/OPERATIONS.md) for deployment hardening, SMTP, backups, and emergency recovery procedures.

## Build & Test Commands

```bash
# Backend: JUnit 5 + MockMvc + in-memory H2; JaCoCo report at backend/target/site/jacoco/index.html
cd backend
./mvnw verify

# Frontend: Vitest + Testing Library, TypeScript check + production build
cd frontend
npm test
npm run test:coverage   # report at frontend/coverage/index.html
npm run build

# Playwright End-to-End & Print-to-PDF suite (requires running backend on :8080 and frontend on :5173)
cd frontend
npm run test:e2e
# Optional: set PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH=/path/to/chrome to use a pre-installed Chromium
# Optional: set CAPTURE_SCREENSHOTS=1 to refresh doc/screenshots/*.png
```

To run the backend suite against PostgreSQL or MariaDB (use an empty database so bootstrap Admin and Liquibase start cleanly):

```bash
# Using the built-in test,postgres or test,mariadb profiles:
cd backend
./mvnw test -Dspring.profiles.active=test,postgres
./mvnw test -Dspring.profiles.active=test,mariadb

# Or against custom datasource credentials:
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/onboarding_diary \
SPRING_DATASOURCE_DRIVER_CLASS_NAME=org.postgresql.Driver \
SPRING_DATASOURCE_USERNAME=od SPRING_DATASOURCE_PASSWORD=secret \
./mvnw test
```

The upgrade-path migration tests run in a scratch schema (PostgreSQL) or scratch database (MariaDB). On MariaDB they are skipped unless the test user may create databases named `od_mig…`, e.g. ``GRANT ALL ON `od_mig%`.* TO 'od'@'%';``.

## Document Guide

| Document | Audience & Purpose |
|---|---|
| [`doc/USER_GUIDE.md`](doc/USER_GUIDE.md) | Role-based guide (Getting Started, Recruit, Manager, Admin) with screenshots from the running app |
| [`doc/RELEASE_NOTES_V3.md`](doc/RELEASE_NOTES_V3.md) | V3 features, Liquibase migrations `020`–`024`, backfill notes, and accepted browser-print differences |
| [`doc/RELEASE_NOTES_V2.md`](doc/RELEASE_NOTES_V2.md) | V2 release notes (email, 2FA, task links, Task Board, Dashboard V2) |
| [`doc/OPERATIONS.md`](doc/OPERATIONS.md) | Deployment, SMTP, TOTP emergency reset, backups, and troubleshooting runbook |
| [`doc/REQUIREMENTS.md`](doc/REQUIREMENTS.md) | Approved V1, V2, and V3 functional and non-functional requirements |
| [`doc/ARCHITECTURE.md`](doc/ARCHITECTURE.md) | System architecture, database schema, security model, and API design |
| [`doc/UX.md`](doc/UX.md) | UX specifications and clickable prototypes: [V1](doc/ux-prototype.html), [V2](doc/ux-v2-prototype.html), [V3](doc/ux-v3-prototype.html) |
| [`doc/PROJECT_PLAN.md`](doc/PROJECT_PLAN.md) | Epics 1–24 delivery plan and acceptance criteria |
| [`doc/QA_REPORT.md`](doc/QA_REPORT.md) | QA verification matrix and test summaries |
| [`doc/reference/Onboarding_Diary_App_Requirements.pdf`](doc/reference/Onboarding_Diary_App_Requirements.pdf) | Original requirements brief |

## Project Layout

```
backend/   Spring Boot API (controller, service, repository, domain, dto, mapper, export, security, exception, config)
           Liquibase changelogs: src/main/resources/db/changelog/
frontend/  React app (src/api, src/auth, src/components, src/features/<area>)
           Playwright E2E & Print-to-PDF suite: e2e/
doc/       User Guide, Release Notes, Operations Runbook, Specs, Prototypes, and screenshots/
```
