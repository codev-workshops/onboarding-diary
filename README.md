# Onboarding Diary

A web application for new recruits to record their onboarding (tasks, issues, feedback and notes), for managers to follow their assigned recruits, and for admins to manage users. The full specification is in [REQUIREMENTS.md](REQUIREMENTS.md).

## Stack

Java 21 · Spring Boot 3.5 (Web, Security, Data JPA, Validation, Actuator + Micrometer) · H2 file database + Flyway · Commons CSV + OpenPDF (embedded Noto Sans / Noto Sans Devanagari fonts, SIL OFL — see `src/main/resources/fonts/OFL.txt`) · HTML/CSS/vanilla JS + Bootstrap 5 (served by Spring Boot, styled with `devin_context/design-system` tokens).

## Run

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev    # http://localhost:8080 with demo data, login hints and the H2 console
./mvnw spring-boot:run                                   # no demo data; create the first admin via app.seed.enabled or the database
SPRING_PROFILES_ACTIVE=prod ./mvnw spring-boot:run      # production profile (see "Profiles")
./mvnw clean verify                                      # all tests + JaCoCo (>= 90% lines overall, >= 80% per package)
scripts/verify-curl.sh                                   # curl verification of a running dev instance
```

Data is stored in `./data/onboarding-diary.mv.db` and survives restarts. Delete the `data/` folder to start over. Demo data is seeded only when `app.seed.enabled=true` (on in the `dev` profile, off by default) and the `users` table is empty, so a default install never ships the known demo passwords.

## Demo accounts (`dev` profile only)

All demo accounts use the password `Password123` and exist only when running with the `dev` profile against an empty database. Never enable `app.seed.enabled` on a shared or production database.

| Username | Role | Notes |
|----------|------|-------|
| `admin` | Admin | Priya Sharma |
| `rahul` | Manager | Manages Ananya and Daniel |
| `sarah` | Manager | Manages Meera |
| `ananya` | New recruit | Day 19 of onboarding |
| `daniel` | New recruit | Has an open CRITICAL issue |
| `meera` | New recruit | Day 26 of onboarding |

## Architecture

```
Browser (static HTML + vanilla JS, Chart.js)  ──JSON /api/**──►  Spring MVC controllers
        │  session cookie + X-XSRF-TOKEN                          │  AccessPolicy / RecruitScope (role, ownership, assignment)
        ▼                                                          ▼
RequestIdFilter ► Spring Security chain (CSRF, headers,      Services (JPA + NamedParameterJdbcTemplate for E1/E2 SQL)
  session auth, ActiveUserFilter, UsernameMdcFilter)           │  AppMetrics (Micrometer) · AuditLog (audit logger)
                                                               ▼
                                         H2 file DB (Flyway V1 schema, V2 performance indexes)
Actuator: /actuator/health{,/liveness,/readiness} · /actuator/info (public) · /actuator/metrics (ADMIN)
```

One Spring Boot process serves the UI and the REST API. Every request gets an `X-Request-Id` that is echoed on the response, written into every log line (`rid=` / ECS `requestId`) and returned in error bodies.

## Profiles

| | `dev` | default (no profile) | `prod` |
|---|---|---|---|
| Demo users and data | seeded into an empty DB | no | no |
| Login-page demo hints, H2 console | on | off | off |
| Self-signup | on | on | off unless `ONBOARDING_SIGNUP_ENABLED=true` |
| Session cookie | `HttpOnly`, `SameSite=Lax` | same | plus `Secure` (serve over HTTPS) |
| Logs | plain text with `[rid=…] [user=…]` | same | JSON (ECS) with `requestId`/`username` fields |
| DB file | `./data/onboarding-diary` | same | `ONBOARDING_DB_PATH` (credentials `ONBOARDING_DB_USER` / `ONBOARDING_DB_PASSWORD`) |

Never use `app.seed.enabled` to bootstrap production: it creates six accounts with the published demo password. Instead start once, privately, with `ONBOARDING_SIGNUP_ENABLED=true` and `--server.address=127.0.0.1` (not reachable from the network or the proxy), sign up the first account, promote it with `UPDATE users SET role = 'ADMIN', manager_id = NULL WHERE username = '<you>'` (H2 shell against `ONBOARDING_DB_PATH`), then restart with signup disabled and create everyone else from the admin UI. Put the app behind a TLS-terminating proxy. Login throttling keys on the socket address, so if you enable `server.forward-headers-strategy`, only do so behind a proxy that overwrites `X-Forwarded-For`.

## Configuration

| Property | Default | Purpose |
|----------|---------|---------|
| `app.datasource.path` | `./data/onboarding-diary` | H2 database file |
| `app.timezone` | `Asia/Kolkata` | Zone used for "today" and week boundaries |
| `app.signup.enabled` | `true` | Allow self-signup of new recruits |
| `app.seed.enabled` | `false` (`true` in `dev`) | Seed demo data into an empty database |
| `app.login-throttle.*` | 5 per user+IP / 5 min, 30 per IP / 15 min | Login throttling |

## Layout

```
src/main/java/com/codev/onboardingdiary/
  config/     security-independent config, seed data, home redirect
  security/   SecurityConfig, AccessPolicy (ownership/assignment rules), LoginThrottle, CSRF handler
  user/       users, auth, profile, admin user management
  task/ issue/ feedback/ note/   diary entries (entity, repository, service, controller, DTOs)
  entry/      shared entry rules, specifications, activity feed
  dashboard/  role dashboards, manager team view, recruit overview
  report/     CSV and PDF report generation
  search/ analytics/   Step 3 global search, tag cloud and dashboard analytics
  observability/       RequestIdFilter, UsernameMdcFilter, AuditLog, AppMetrics, AppInfoContributor
src/main/resources/
  db/migration/V1__init_schema.sql, V2__performance_indexes.sql
  static/     HTML pages, css/, js/ (api.js, ui.js, entries.js, export.js, pages/*)
```

## Step 3 features

- **Global search & tag filtering** (`/search.html`, `GET /api/search`, `GET /api/tags`): one search box in the navbar searches tasks, issues, feedback and notes within the caller's scope (recruit: own diary, manager: assigned recruits, admin: everyone), with type, tag (all/any), recruit and date filters. Every tag chip links to its search.
- **Dashboard analytics charts** (`GET /api/analytics/recruits/{id}`, `GET /api/analytics/team`): weekly or daily series for tasks completed/logged, issues opened vs resolved, average days to resolve, feedback and notes, plus time spent per tag. Rendered with Chart.js (bundled WebJar, MIT) with a data-table fallback; clicking a bar opens the matching entries.

## Production hardening

### Observability

| Endpoint | Access | Notes |
|---|---|---|
| `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` | public | status only; component details (db, disk) for admins |
| `/actuator/info` | public | `app.name`, `app.version`, `app.profiles`, `app.mode`, `build.*`, `java.*` — no environment values |
| `/actuator/metrics`, `/actuator/metrics/{name}` | `ADMIN` | everything else (`env`, `beans`, `configprops`, `heapdump`, `loggers`, …) is disabled (`management.endpoints.access.default=none`) and returns 404 |

Custom metrics (pre-registered, so they show up at 0):

| Metric | Type | Tags |
|---|---|---|
| `onboarding.auth.logins` | counter | `outcome=success\|failure\|throttled` |
| `onboarding.entries.created` | counter | `type=task\|issue\|feedback\|note` |
| `onboarding.reports.exported` | counter | `format=csv\|pdf`, `scope=recruit\|team` |
| `onboarding.search.duration` | timer (p50/p95/p99) | — |

### Request correlation and audit logs

`RequestIdFilter` runs before Spring Security. It accepts an incoming `X-Request-Id` (only `A-Z a-z 0-9 -` are kept, max 64 chars) or generates a UUID, echoes it on every response (including 401/403/404/405/429/500), and puts `requestId` and the authenticated `username` into the SLF4J MDC.

Security events go to the `audit` logger as `event=… key=value` lines (and as structured key-values in ECS output):
`auth.login.success|failure|throttled`, `auth.signup`, `admin.user.created|updated|role_changed|enabled|disabled|password_reset|deleted`, `manager.assignment.changed`, `report.exported`.
Values are stripped of control characters (no log forging). Passwords, CSRF tokens and session IDs are never logged; `AuditLoggingTest` asserts this.

### Security

- Headers on every response: `Content-Security-Policy` (`default-src 'self'; script-src 'self'; frame-ancestors 'none'; …`), `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy`, `Cross-Origin-Opener-Policy: same-origin`, and `Cache-Control: no-cache, no-store, max-age=0, must-revalidate` (asserted by `SecurityHeadersTest`).
- CSV exports prefix `'` to any cell starting with `=`, `+`, `-`, `@`, tab or CR, in every column (`CsvInjectionTest`).
- Dependencies: Spring Boot 3.5.16 (latest 3.5.x). An OSV scan of the resolved dependency tree found CVEs in Boot-managed Tomcat, Jackson and log4j-api, so `pom.xml` pins the fixed patch releases (`tomcat.version` 10.1.62, `jackson-bom.version` 2.21.9, `log4j2.version` 2.25.5). The two remaining `spring-webmvc` 6.2.19 advisories (GHSA-j9f9-w8pj-32f8 SSE rendering, GHSA-pc63-qcmh-9cmg `XsltView`) are fixed only in Spring Framework 7 and affect features this app does not use (no `SseEmitter`, no XSLT views). OpenPDF moved to 2.4.0, Chart.js to 4.6.2 and JaCoCo to 0.8.16.

### Performance

- Manager dashboard and team views use grouped queries, so their SQL statement count does not grow with team size (`PerformanceTest` asserts this, plus statement budgets and a < 250 ms median on the seed data for `/api/dashboard`, `/api/search` and `/api/analytics/*`).
- Search pages are capped at 100 results (`size` > 100 returns 400), and the tag cloud returns at most 50 tags.
- `V2__performance_indexes.sql` adds composite indexes for analytics and date-range scans.

### Error contract

Every error (400 validation/malformed JSON/invalid enum or date, 401, 403 incl. CSRF, 404, 405, 406, 409 duplicate/stale `version`/manager with recruits, 429, 500, and container-level errors via `/error`) returns:

```json
{"timestamp":"2026-11-28T14:00:00Z","status":409,"error":"Conflict","message":"…","path":"/api/tasks/7","requestId":"5f0c…","fieldErrors":[]}
```

## curl verification

`scripts/verify-curl.sh [base-url]` runs about 80 checks against a running `dev` instance and exits non-zero on any failure. The core calls:

```bash
BASE=http://localhost:8080
curl -s $BASE/actuator/health                       # {"status":"UP"}
curl -s $BASE/actuator/health/readiness             # {"status":"UP"}
curl -s $BASE/actuator/info                         # app name/version/mode, build, java
curl -si -H 'X-Request-Id: demo-123' $BASE/api/auth/me | grep -iE '^(HTTP|x-request-id)'   # 401 + X-Request-Id: demo-123

# Log in (session cookie + CSRF token from the XSRF-TOKEN cookie)
curl -s -c jar -b jar $BASE/api/auth/csrf > /dev/null
XSRF=$(awk '$6=="XSRF-TOKEN"{print $7}' jar)
curl -s -c jar -b jar -H "X-XSRF-TOKEN: $XSRF" -H 'Content-Type: application/json' \
     -d '{"username":"admin","password":"Password123"}' $BASE/api/auth/login

curl -s -b jar $BASE/actuator/metrics/onboarding.auth.logins
curl -s -b jar "$BASE/api/search?q=payments&types=TASK,ISSUE&size=20"
curl -s -b jar "$BASE/api/tags"
curl -s -b jar "$BASE/api/analytics/team?granularity=week"
MANAGER_ID=$(curl -s -b jar $BASE/api/admin/managers | python3 -c 'import json,sys; print(json.load(sys.stdin)[0]["id"])')
curl -s -b jar -o team.csv "$BASE/api/reports/team?managerId=$MANAGER_ID&from=2026-11-01&to=2026-11-28&format=csv"
curl -s -b jar -o team.pdf "$BASE/api/reports/team?managerId=$MANAGER_ID&from=2026-11-01&to=2026-11-28&format=pdf"
```
