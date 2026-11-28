# Onboarding Diary

A web application for new recruits to record their onboarding (tasks, issues, feedback and notes), for managers to follow their assigned recruits, and for admins to manage users. The full specification is in [REQUIREMENTS.md](REQUIREMENTS.md).

## Stack

Java 21 · Spring Boot 3.5 (Web, Security, Data JPA, Validation) · H2 file database + Flyway · Commons CSV + OpenPDF (embedded Noto Sans / Noto Sans Devanagari fonts, SIL OFL — see `src/main/resources/fonts/OFL.txt`) · HTML/CSS/vanilla JS + Bootstrap 5 (served by Spring Boot, styled with `devin_context/design-system` tokens).

## Run

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev    # http://localhost:8080 with demo data, login hints and the H2 console
./mvnw spring-boot:run                                   # no demo data; create the first admin via app.seed.enabled or the database
./mvnw clean verify                                      # tests + JaCoCo coverage check (>= 80% lines)
```

Data is stored in `./data/onboarding-diary.mv.db` and survives restarts. Delete the `data/` folder to start over. Demo data is seeded only when `app.seed.enabled=true` (on in the `dev` profile, off by default) and the `users` table is empty, so a default install never ships the known demo passwords.

## Demo accounts

All demo accounts use the password `Password123` and exist only when running with the `dev` profile.

| Username | Role | Notes |
|----------|------|-------|
| `admin` | Admin | Priya Sharma |
| `rahul` | Manager | Manages Ananya and Daniel |
| `sarah` | Manager | Manages Meera |
| `ananya` | New recruit | Day 19 of onboarding |
| `daniel` | New recruit | Has an open CRITICAL issue |
| `meera` | New recruit | Day 26 of onboarding |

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
src/main/resources/
  db/migration/V1__init_schema.sql
  static/     HTML pages, css/, js/ (api.js, ui.js, entries.js, export.js, pages/*)
```

## Step 3 features

- **Global search & tag filtering** (`/search.html`, `GET /api/search`, `GET /api/tags`): one search box in the navbar searches tasks, issues, feedback and notes within the caller's scope (recruit: own diary, manager: assigned recruits, admin: everyone), with type, tag (all/any), recruit and date filters. Every tag chip links to its search.
- **Dashboard analytics charts** (`GET /api/analytics/recruits/{id}`, `GET /api/analytics/team`): weekly or daily series for tasks completed/logged, issues opened vs resolved, average days to resolve, feedback and notes, plus time spent per tag. Rendered with Chart.js (bundled WebJar, MIT) with a data-table fallback; clicking a bar opens the matching entries.
