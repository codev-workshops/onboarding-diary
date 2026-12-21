# Onboarding Diary

A web application for new recruits to document their onboarding journey. Recruits log tasks, issues, feedback and notes; managers follow their assigned recruits read-only and generate reports; admins manage users and see everything.

The full specification is in the requirements document ([PR #240](https://github.com/codev-workshops/onboarding-diary/pull/240)).

## Stack

| Part              | Technology                                                           |
| ----------------- | -------------------------------------------------------------------- |
| `apps/web`        | React 18, Vite, Tailwind CSS, TanStack Query, React Hook Form        |
| `apps/api`        | NestJS REST API under `/api/v1`, OpenAPI docs at `/api/docs`         |
| `packages/shared` | Zod schemas and TypeScript types used by both the web and API        |
| `apps/e2e`        | Playwright end-to-end and axe-core accessibility tests               |
| Database          | PostgreSQL 16 with Prisma 7                                          |
| Auth              | Email/password (Argon2id), JWT access token, httpOnly refresh cookie |

## Prerequisites

- Node.js 24 (see `.nvmrc`; with nvm run `nvm use`)
- pnpm 12 (`corepack enable` picks up the version pinned in `package.json`)
- Docker, for the local database and the API integration tests

## Getting started

```bash
cp .env.example .env     # local settings; the defaults work as-is
pnpm install
pnpm db:up               # start PostgreSQL 16 in Docker on 127.0.0.1:5432
pnpm db:migrate          # apply migrations and generate the Prisma client
pnpm db:seed             # demo users and sample entries (development only)
pnpm dev                 # API on http://localhost:3000, web on http://localhost:5173
```

Open http://localhost:5173 and log in with one of the demo users. Their passwords are the `SEED_*_PASSWORD` values in your `.env`.

| Role    | Email                      | Name        |
| ------- | -------------------------- | ----------- |
| Admin   | `admin@onboarding.local`   | Admin User  |
| Manager | `manager@onboarding.local` | Maya Perera |
| Recruit | `recruit@onboarding.local` | Nimal Silva |

Nimal reports to Maya. New sign-ups are recruits with no manager until an admin assigns one.

## Configuration

All settings are read from `.env` at the repository root (see `.env.example`).

| Variable            | Purpose                                                                                                                  |
| ------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| `NODE_ENV`          | `development` locally. Any other value marks the refresh cookie `Secure`; `production` also requires `JWT_ACCESS_SECRET` |
| `PORT`              | API port (default `3000`)                                                                                                |
| `WEB_ORIGIN`        | Origin allowed by CORS (default `http://localhost:5173`)                                                                 |
| `JWT_ACCESS_SECRET` | Signs access tokens; has a development-only default. Generate with `openssl rand -base64 48`                             |
| `DATABASE_URL`      | PostgreSQL connection string for Prisma                                                                                  |
| `POSTGRES_*`        | Credentials and port of the Docker Compose database                                                                      |
| `SEED_*_PASSWORD`   | Demo user passwords for `pnpm db:seed` (12+ characters)                                                                  |

## Scripts

Run from the repository root.

| Command           | What it does                                                            |
| ----------------- | ----------------------------------------------------------------------- |
| `pnpm dev`        | Builds `packages/shared`, then runs the API and web in watch mode       |
| `pnpm build`      | Builds every package                                                    |
| `pnpm test`       | Unit and integration tests (Vitest; API tests need Docker)              |
| `pnpm test:e2e`   | Playwright end-to-end and accessibility tests (see below)               |
| `pnpm lint`       | ESLint                                                                  |
| `pnpm typecheck`  | TypeScript in every package                                             |
| `pnpm format`     | Prettier (`pnpm format:check` to verify only)                           |
| `pnpm db:up`      | Starts the database container (`pnpm db:down` stops it)                 |
| `pnpm db:migrate` | Creates/applies migrations in development                               |
| `pnpm db:seed`    | Seeds demo data; safe to run more than once                             |
| `pnpm db:reset`   | Drops the database, re-applies migrations and seeds (not in production) |

## Tests

- **Unit and integration:** `pnpm test`. API integration tests start a throwaway PostgreSQL with Testcontainers, so Docker must be running.
- **End-to-end:** the Playwright suite in `apps/e2e` drives the built app as each role, checks responsive layouts at phone, tablet and desktop widths, and scans every page with axe-core (WCAG 2.1 AA; serious and critical violations fail the test).

  ```bash
  pnpm --filter @onboarding-diary/e2e e2e:install   # once: Chromium and its system libraries
  pnpm db:up && pnpm db:seed && pnpm build
  pnpm test:e2e
  ```

  Playwright starts the built API and `vite preview` on http://localhost:4173, or reuses servers that are already running. To test a running dev server instead, set `E2E_BASE_URL=http://localhost:5173`. Tests create their own uniquely named records, so they can run against a seeded database repeatedly.

CI runs format, lint, typecheck, unit/integration tests and the build, plus the end-to-end suite against a PostgreSQL service.

## Troubleshooting

- **Blank page after switching branches:** stop Vite, delete `apps/web/node_modules/.vite`, and run `pnpm dev` again.
- **"Too many failed login attempts":** the API allows 5 failed logins per email and per IP address in 15 minutes. The count is kept in memory, so restarting the API clears it.
- **Database connection refused:** check `pnpm db:up` is running and `POSTGRES_PORT` matches the port in `DATABASE_URL`.

## Deployment notes

- Set `NODE_ENV=production`, a strong `JWT_ACCESS_SECRET` and the real `WEB_ORIGIN`. Run `pnpm --filter @onboarding-diary/api db:deploy` to apply migrations; never run the seed in production.
- The login and report-download limits are kept in each API instance's memory. Move them to shared storage before running more than one instance.
- Behind a reverse proxy, configure Express to trust it, or every request will appear to come from the proxy's IP address and share one login limit.
