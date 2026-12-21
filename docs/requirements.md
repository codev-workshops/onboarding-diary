# Onboarding Diary — Requirements Specification

Status: **Final (v1.0)** — elaborated from `Onboarding_Diary_App_Requirements.pdf` (Step 1).
All open questions from review have been resolved; see [§9 Decision Log](#9-decision-log).

## Contents

1. [Overview](#1-overview)
2. [Tech Stack](#2-tech-stack)
3. [Roles & Access Control](#3-roles--access-control)
4. [User Stories & Acceptance Criteria](#4-user-stories--acceptance-criteria)
5. [Data Model](#5-data-model)
6. [REST API](#6-rest-api)
7. [UI Routes & Flows](#7-ui-routes--flows)
8. [Validation Rules](#8-validation-rules)
9. [Decision Log](#9-decision-log)
10. [Seed Data](#10-seed-data)
11. [Step 3 — Suggested Extensions](#11-step-3--suggested-extensions)

---

## 1. Overview

A responsive web application for new recruits to document their onboarding journey. Recruits log daily
**tasks**, **issues/blockers**, **feedback about the onboarding process**, and **free-form notes**.
Managers view the entries of recruits they oversee and generate downloadable reports. Admins manage
users and can view all data.

Out of scope for the MVP: email delivery, SSO, file attachments, audit log, optimistic locking, soft delete.

---

## 2. Tech Stack

| Layer          | Choice                                                                                                                                                  | Rationale                                                                      |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------ |
| Repo layout    | pnpm workspaces monorepo: `apps/web`, `apps/api`, `packages/shared`                                                                                     | One source of truth for Zod schemas, enums and types used by client and server |
| Frontend       | React 18 + Vite + TypeScript, React Router, TanStack Query, React Hook Form + Zod, Tailwind CSS + shadcn/ui                                             | Fast DX, accessible primitives, straightforward responsive layouts             |
| Backend        | NestJS (TypeScript) REST API, OpenAPI/Swagger at `/api/docs`                                                                                            | Guards/pipes/interceptors map cleanly to RBAC and validation; self-documenting |
| Database / ORM | PostgreSQL 16 + Prisma                                                                                                                                  | Relational data, typed client, migrations and seeding                          |
| Auth           | Email + password (argon2id). JWT access token (15 min) in memory; refresh token (7 days, rotated) in an `httpOnly`, `Secure`, `SameSite=Lax` cookie     | Matches requirements; no external IdP                                          |
| PDF / CSV      | `pdfmake` (server-side), `csv-stringify` (streamed, UTF-8 with BOM), `archiver` for combined CSV zip                                                    | Lightweight, no headless browser                                               |
| Testing        | Vitest + Testing Library (web), Vitest + Supertest + Testcontainers-Postgres (api; NestJS 12 is ESM-only, so Jest is not used), Playwright E2E per role | Unit, real-DB integration, and role-based E2E                                  |
| Tooling        | ESLint + Prettier, Husky + lint-staged, Docker Compose (Postgres), GitHub Actions CI (lint, typecheck, test, build)                                     |                                                                                |

**Alternative considered — Next.js 15 full-stack (App Router + Prisma + Auth.js).** One deployable and less
boilerplate, so faster to MVP. Trade-offs: the REST surface is less explicit (Server Actions), authorization
checks are spread across actions/handlers instead of central guards, and PDF generation is subject to
serverless time/size limits if hosted on Vercel. Rejected in favour of an explicit, testable REST API.

---

## 3. Roles & Access Control

### 3.1 Roles

| Role      | Description                                                                                       |
| --------- | ------------------------------------------------------------------------------------------------- |
| `RECRUIT` | Logs tasks, issues, feedback and notes. Default role for every self sign-up.                      |
| `MANAGER` | Read-only access to entries of recruits assigned to them; generates reports for them.             |
| `ADMIN`   | Manages users (role, department, start date, manager, active flag); read-only access to all data. |

### 3.2 Access matrix

| Capability                                              | Recruit  | Manager                                      | Admin                 |
| ------------------------------------------------------- | -------- | -------------------------------------------- | --------------------- |
| Sign up / log in / edit own profile / change password   | ✓        | ✓                                            | ✓                     |
| Tasks, Issues, Feedback, Notes — create / edit / delete | Own only | ✗                                            | ✗                     |
| Tasks, Issues, Feedback, Notes — read                   | Own      | Assigned recruits (incl. all feedback types) | All users             |
| Dashboard                                               | Own      | Assigned recruits (one or all)               | Any user (one or all) |
| Reports (PDF / CSV)                                     | Own      | Assigned recruits                            | Any user              |
| List recruits (`/recruits`)                             | ✗        | Assigned only                                | All                   |
| Manage users                                            | ✗        | ✗                                            | ✓                     |

### 3.3 Scope rule

An entry owned by user `O` is **in scope** for the caller `C` when:

```
C.id == O.id                        // owner
OR (C.role == MANAGER AND O.managerId == C.id)
OR  C.role == ADMIN
```

- Out-of-scope resources return **404** (never reveal existence).
- A role that can never perform an action (e.g. Manager calling `POST /tasks`) returns **403**.
- Only the owner may create, update or delete an entry, regardless of role.

---

## 4. User Stories & Acceptance Criteria

### 4.1 Authentication & Profile (all roles)

**AU1 — Sign up.** As a visitor, I can create an account with name, email, password, department and start date.

- Account is created with role `RECRUIT`, `isActive = true`, no manager; user is logged in and redirected to `/dashboard`.
- Duplicate email → `409 EMAIL_TAKEN`, shown inline on the email field.
- The sign-up form has no role selector.

**AU2 — Log in / out.** As a user, I can log in with email and password and log out.

- Invalid credentials → single generic message ("Invalid email or password").
- 5 failed attempts per email or IP within 15 min → `429 RATE_LIMITED`.
- Deactivated users cannot log in (same generic message).
- Logout revokes the refresh token and clears the cookie.
- Expired access tokens refresh silently; if refresh fails, user is redirected to `/login?next=<path>` and returned there after login.

**AU3 — Profile.** As a user, I can view and edit my name, department and start date and change my password.

- Email and role are displayed read-only.
- Password change requires the current password, revokes all other refresh tokens and immediately invalidates every earlier access token (via `User.tokenVersion`); the current client gets new tokens.

### 4.2 New Recruit

**R1 — Task log.** Create, edit, delete tasks (date, title, description, category, status, priority).

- Delete requires confirmation; it is a hard delete.
- List filters: date range, category, status (plus priority); sorted by date desc by default; paginated (20/page).
- Filter state is reflected in the URL query string.

**R2 — Issue log.** Create, edit, delete issues (date, title, description, severity, status, resolution notes).

- Filters: status, severity (plus date range).
- `resolutionNotes` is required when `status = RESOLVED`; server sets `resolvedAt`. Moving out of `RESOLVED` clears `resolvedAt` (notes are kept).

**R3 — Feedback notes.** Create, edit, delete feedback about the onboarding process (date, subject, type, details).

- `type ∈ {POSITIVE, SUGGESTION, CONCERN}`.
- Filters: type, date range.
- Visible to the recruit's assigned manager and to admins (no anonymity in MVP).

**R4 — Additional notes.** Create, edit, delete free-form notes (date, title, content, tags).

- Filters: tag, date range, free-text `q` on title/content.
- Content supports Markdown (rendered sanitized).

**R5 — Dashboard.** See my onboarding at a glance.

- Date range defaults to **All time**; presets: _This week_, _Last 30 days_, _All time_, _Custom range_.
- Summary count cards for tasks, issues, feedback, notes within the range.
- Task completion progress: `done / total` tasks and percentage, as a progress bar.
- Open issues (status ≠ `RESOLVED`) total and breakdown by severity.
- 5 most recent entries across all four types (type icon, date, title, link).

**R6 — Reports.** Download my own report.

- Choose date range, type (`tasks`, `issues`, `feedback`, `combined`), and for `combined` an **Include notes** checkbox (off by default).
- Preview on screen, then download as PDF or CSV.

### 4.3 Manager

**M1 — My recruits.** See a list of recruits assigned to me: name, department, start date, days since start, task completion %, open issues, last activity date.

**M2 — View a recruit's entries.** Open a recruit and browse Tasks / Issues / Feedback / Notes tabs.

- Same filters as the recruit's own views; strictly read-only (no create/edit/delete controls; write calls → 403).
- Unassigned recruit → 404.

**M3 — Dashboard.** View the dashboard for one assigned recruit or aggregated across all of them (recruit selector at the top).

**M4 — Reports.** Generate a report for an assigned recruit with the same options as R6.

### 4.4 Admin

**A1 — Users list.** Search by name/email; filter by role, active state, manager, and "unassigned recruits".

**A2 — Edit user.** Change role, department, start date and manager.

- `managerId` is only allowed when the target role is `RECRUIT` and must reference an active `MANAGER` that is not the user themself.
- Changing a user's role away from `RECRUIT` clears their `managerId`.
- Changing a `MANAGER` to another role unassigns all their recruits (`managerId = null`).

**A3 — Deactivate / reactivate.** Toggle `isActive`.

- Deactivation revokes all refresh tokens.
- An admin cannot deactivate themself; the last active admin cannot be deactivated or demoted (`422 INVALID_STATE`).
- Deactivated users' entries remain visible to managers/admins, labelled "(inactive)".

**A4 — View all data.** Read-only access to any user's entries, dashboard and reports.

### 4.5 Edge cases

| Case                              | Behaviour                                                                                                                                     |
| --------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| Recruit with no manager           | Visible only to admins; appears under "Unassigned recruits" filter                                                                            |
| Recruit promoted to Manager/Admin | Keeps own entries; they remain viewable/reportable but are no longer creatable (create endpoints are `RECRUIT`-only)                          |
| Manager reassigned                | Old manager loses access immediately; new manager gains access to full history                                                                |
| Entry dates                       | Calendar dates (no time); "today" evaluated in the browser's timezone and validated server-side with ±1 day tolerance                         |
| Empty states                      | Every list, dashboard widget and report shows an explicit empty state; empty reports still download with headers / "No entries in this range" |

---

## 5. Data Model

### 5.1 Enums (`packages/shared`)

| Enum            | Values                                                                                                                                                                  |
| --------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `Role`          | `RECRUIT`, `MANAGER`, `ADMIN`                                                                                                                                           |
| `TaskCategory`  | `TRAINING`, `SETUP`, `DOCUMENTATION`, `MEETING`, `SHADOWING`, `PROJECT_WORK`, `OTHER` (labels: Training, Setup, Documentation, Meeting, Shadowing, Project Work, Other) |
| `TaskStatus`    | `TODO`, `IN_PROGRESS`, `DONE`                                                                                                                                           |
| `Priority`      | `LOW`, `MEDIUM`, `HIGH`                                                                                                                                                 |
| `IssueSeverity` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`                                                                                                                                     |
| `IssueStatus`   | `OPEN`, `IN_PROGRESS`, `RESOLVED`                                                                                                                                       |
| `FeedbackType`  | `POSITIVE`, `SUGGESTION`, `CONCERN`                                                                                                                                     |
| `ReportType`    | `tasks`, `issues`, `feedback`, `combined`                                                                                                                               |
| `ReportFormat`  | `json`, `pdf`, `csv`                                                                                                                                                    |

### 5.2 Entities

**User**

| Field                    | Type        | Notes                                                                                              |
| ------------------------ | ----------- | -------------------------------------------------------------------------------------------------- |
| `id`                     | uuid        | PK                                                                                                 |
| `email`                  | text        | unique, stored lowercase                                                                           |
| `passwordHash`           | text        | argon2id                                                                                           |
| `name`                   | text        |                                                                                                    |
| `role`                   | `Role`      | default `RECRUIT`                                                                                  |
| `department`             | text        |                                                                                                    |
| `startDate`              | date        |                                                                                                    |
| `managerId`              | uuid?       | FK → User; only set when `role = RECRUIT`                                                          |
| `isActive`               | boolean     | default `true`                                                                                     |
| `tokenVersion`           | int         | default `0`; incremented on password change, which invalidates every access token issued before it |
| `createdAt`, `updatedAt` | timestamptz |                                                                                                    |

**RefreshToken** — `id`, `userId` (FK, cascade), `tokenHash`, `expiresAt`, `revokedAt?`, `createdAt`.

**TaskEntry** — `id`, `ownerId` (FK → User, cascade), `date` (date), `title`, `description?`, `category` (`TaskCategory`), `status` (`TaskStatus`, default `TODO`), `priority` (`Priority`, default `MEDIUM`), `createdAt`, `updatedAt`.

**IssueEntry** — `id`, `ownerId`, `date`, `title`, `description`, `severity` (`IssueSeverity`), `status` (`IssueStatus`, default `OPEN`), `resolutionNotes?`, `resolvedAt?` (timestamptz), `createdAt`, `updatedAt`.

**FeedbackNote** — `id`, `ownerId`, `date`, `subject`, `type` (`FeedbackType`), `details`, `createdAt`, `updatedAt`.

**AdditionalNote** — `id`, `ownerId`, `date`, `title`, `content`, `tags` (text[]), `createdAt`, `updatedAt`.

### 5.3 Relationships & indexes

```
User (manager) 1 ──< User (recruit)          via User.managerId (ON DELETE SET NULL)
User           1 ──< TaskEntry | IssueEntry | FeedbackNote | AdditionalNote   via ownerId (ON DELETE CASCADE)
User           1 ──< RefreshToken
```

- `(ownerId, date)` on all four entry tables.
- `(ownerId, status)` on `TaskEntry` and `IssueEntry`.
- `(ownerId, type)` on `FeedbackNote`.
- GIN index on `AdditionalNote.tags`.
- `(managerId)` on `User`.

---

## 6. REST API

### 6.1 Conventions

- Base path: `/api/v1`. JSON request/response. Dates `YYYY-MM-DD`; timestamps ISO 8601 UTC.
- Auth: `Authorization: Bearer <accessToken>`; refresh token via `httpOnly` cookie on `/api/v1/auth/*`.
- Unknown body fields are rejected (`whitelist + forbidNonWhitelisted`); strings are trimmed.
- List response: `{ "data": T[], "page": 1, "pageSize": 20, "total": 57 }`
- Single response: `{ "data": T }`
- Error response:

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Validation failed",
    "details": [{ "field": "title", "message": "Must be 3–120 characters" }]
  }
}
```

| HTTP | `code`             | When                                                         |
| ---- | ------------------ | ------------------------------------------------------------ |
| 400  | `VALIDATION_ERROR` | Body/query fails schema or business rule                     |
| 401  | `UNAUTHENTICATED`  | Missing/invalid/expired access token or bad credentials      |
| 403  | `FORBIDDEN`        | Role can never perform this action                           |
| 404  | `NOT_FOUND`        | Resource missing **or out of scope**                         |
| 409  | `EMAIL_TAKEN`      | Email already registered                                     |
| 422  | `INVALID_STATE`    | e.g. deactivating/demoting the last admin, self-deactivation |
| 429  | `RATE_LIMITED`     | Login attempts, report exports                               |

Guard legend: **P** public · **A** any authenticated · **R / M / Ad** role · **S** scope rule (§3.3) · **O** owner only.

### 6.2 Auth & profile

| Method | Path            | Guard  | Body / query                                       | Success                                       |
| ------ | --------------- | ------ | -------------------------------------------------- | --------------------------------------------- |
| POST   | `/auth/signup`  | P      | `{ name, email, password, department, startDate }` | `201 { accessToken, user }` + refresh cookie  |
| POST   | `/auth/login`   | P      | `{ email, password }`                              | `200 { accessToken, user }` + refresh cookie  |
| POST   | `/auth/refresh` | cookie | —                                                  | `200 { accessToken }` (rotates refresh token) |
| POST   | `/auth/logout`  | cookie | —                                                  | `204` (works with an expired access token)    |
| GET    | `/me`           | A      | —                                                  | `200 { data: User }`                          |
| PATCH  | `/me`           | A      | `{ name?, department?, startDate? }`               | `200 { data: User }`                          |
| POST   | `/me/password`  | A      | `{ currentPassword, newPassword }`                 | `200 { accessToken }` + new refresh cookie    |

`User` response shape (never includes `passwordHash`):

```json
{
  "id": "…",
  "email": "…",
  "name": "…",
  "role": "RECRUIT",
  "department": "Engineering",
  "startDate": "2026-12-01",
  "isActive": true,
  "manager": { "id": "…", "name": "…" }
}
```

### 6.3 Users (Admin) & recruits (Manager/Admin)

| Method | Path            | Guard     | Body / query                                                | Success                        |
| ------ | --------------- | --------- | ----------------------------------------------------------- | ------------------------------ |
| GET    | `/users`        | Ad        | `?q&role&isActive&managerId&unassigned&page&pageSize&sort`  | `200` list of `User`           |
| GET    | `/users/:id`    | Ad        | —                                                           | `200 { data: User }`           |
| PATCH  | `/users/:id`    | Ad        | `{ role?, department?, startDate?, managerId?, isActive? }` | `200 { data: User }`           |
| GET    | `/recruits`     | M, Ad     | `?q&page&pageSize`                                          | `200` list of `RecruitSummary` |
| GET    | `/recruits/:id` | M, Ad + S | —                                                           | `200 { data: RecruitSummary }` |

`RecruitSummary`: `User` + `{ daysSinceStart, taskCompletion: { done, total, pct }, openIssues, lastActivityAt }`.

### 6.4 Entries (`tasks`, `issues`, `feedback`, `notes`)

All four resources share the same shape:

| Method | Path              | Guard | Body / query                                   | Success                             |
| ------ | ----------------- | ----- | ---------------------------------------------- | ----------------------------------- |
| GET    | `/{resource}`     | A + S | `ownerId?` + common + resource filters (below) | `200` list                          |
| POST   | `/{resource}`     | R     | entry body                                     | `201 { data }` (`ownerId` = caller) |
| GET    | `/{resource}/:id` | A + S | —                                              | `200 { data }`                      |
| PATCH  | `/{resource}/:id` | O     | partial entry body                             | `200 { data }`                      |
| DELETE | `/{resource}/:id` | O     | —                                              | `204`                               |

- `ownerId`: ignored for Recruits (always self). Optional for Managers/Admins — if omitted, returns all in-scope entries and each item includes `owner: { id, name }`; if provided and out of scope → 404.
- Common query: `from`, `to`, `page` (default 1), `pageSize` (default 20, max 100), `sort` (default `date:desc`).

| Resource   | Body fields                                                    | Extra filters                | Allowed `sort`                                             |
| ---------- | -------------------------------------------------------------- | ---------------------------- | ---------------------------------------------------------- |
| `tasks`    | `date, title, description?, category, status, priority`        | `category, status, priority` | `date:asc`, `date:desc`, `priority:desc`, `createdAt:desc` |
| `issues`   | `date, title, description, severity, status, resolutionNotes?` | `status, severity`           | `date:asc`, `date:desc`, `severity:desc`, `createdAt:desc` |
| `feedback` | `date, subject, type, details`                                 | `type`                       | `date:asc`, `date:desc`, `createdAt:desc`                  |
| `notes`    | `date, title, content, tags[]`                                 | `tag, q`                     | `date:asc`, `date:desc`, `createdAt:desc`                  |

Multi-value filters accept comma-separated values, e.g. `?status=OPEN,IN_PROGRESS`.

### 6.5 Dashboard

`GET /dashboard?ownerId&from&to` — Guard A + S. `ownerId` omitted → self (Recruit) or all in-scope recruits (Manager/Admin). `from`/`to` omitted → all time.

```json
{
  "data": {
    "counts": { "tasks": 24, "issues": 6, "feedback": 5, "notes": 9 },
    "taskCompletion": { "done": 15, "total": 24, "pct": 62.5 },
    "openIssues": { "total": 3, "bySeverity": { "LOW": 1, "MEDIUM": 1, "HIGH": 1, "CRITICAL": 0 } },
    "recent": [
      {
        "type": "task",
        "id": "…",
        "date": "2026-12-18",
        "title": "…",
        "owner": { "id": "…", "name": "…" }
      }
    ]
  }
}
```

### 6.6 Reports

`GET /reports?ownerId&from&to&type&includeNotes&format` — Guard A + S.

| Param          | Rules                                                     |
| -------------- | --------------------------------------------------------- |
| `ownerId`      | Required for Manager/Admin; ignored for Recruit           |
| `from`, `to`   | Required                                                  |
| `type`         | `tasks` \| `issues` \| `feedback` \| `combined`           |
| `includeNotes` | Boolean, default `false`; only valid with `type=combined` |
| `format`       | `json` (preview) \| `pdf` \| `csv`                        |

- `json` → `200 { data: { owner, from, to, summary, sections: { tasks?, issues?, feedback?, notes? } } }` (sections capped to 10 rows each for preview, with totals).
- `pdf` → `application/pdf`: cover/summary page (owner, department, start date, range, counts, completion %, open issues) followed by one table section per included type.
- `csv` → single type: `text/csv`; `combined`: `application/zip` containing one CSV per included type.
- Filename: `Content-Disposition: attachment; filename="onboarding-<owner-slug>-<type>-<from>_<to>.<ext>"`.
- CSV columns:
  - tasks: `date,title,description,category,status,priority,createdAt,updatedAt`
  - issues: `date,title,description,severity,status,resolutionNotes,resolvedAt,createdAt,updatedAt`
  - feedback: `date,subject,type,details,createdAt,updatedAt`
  - notes: `date,title,content,tags,createdAt,updatedAt` (tags `;`-joined)
- CSV cells beginning with `=`, `+`, `-`, `@` are prefixed with `'` to prevent formula injection.

---

## 7. UI Routes & Flows

### 7.1 Routes

| Path                                                                | Roles                                               | Purpose                                          |
| ------------------------------------------------------------------- | --------------------------------------------------- | ------------------------------------------------ |
| `/signup`, `/login`                                                 | Public (logged-in users redirected to `/dashboard`) | Auth                                             |
| `/`                                                                 | —                                                   | Redirect to `/dashboard` or `/login`             |
| `/dashboard`                                                        | All                                                 | Dashboard (recruit selector for M/Ad)            |
| `/profile`                                                          | All                                                 | Profile & password                               |
| `/tasks`, `/tasks/new`, `/tasks/:id`, `/tasks/:id/edit`             | Recruit                                             | Task log                                         |
| `/issues`, `/issues/new`, `/issues/:id`, `/issues/:id/edit`         | Recruit                                             | Issue log                                        |
| `/feedback`, `/feedback/new`, `/feedback/:id`, `/feedback/:id/edit` | Recruit                                             | Feedback notes                                   |
| `/notes`, `/notes/new`, `/notes/:id`, `/notes/:id/edit`             | Recruit                                             | Additional notes                                 |
| `/recruits`                                                         | Manager, Admin                                      | Recruit list                                     |
| `/recruits/:id/(tasks\|issues\|feedback\|notes)`                    | Manager, Admin                                      | Read-only recruit entries                        |
| `/reports`                                                          | All                                                 | Report builder (`?ownerId=` pre-selects recruit) |
| `/admin/users`, `/admin/users/:id`                                  | Admin                                               | User management                                  |
| `/403`, `*`                                                         | All                                                 | Forbidden / not found                            |

Navigation items are role-filtered; direct navigation to a forbidden route renders `/403`.

### 7.2 Responsive layout

- **≥ 1024 px:** persistent sidebar navigation, data tables, filters inline above the table.
- **640–1023 px:** collapsible sidebar, tables with horizontal scroll for secondary columns.
- **< 640 px:** top bar + bottom tab bar (Home, Tasks, Issues, Feedback, More); tables become cards; filters open in a bottom sheet; floating "+" button for new entries; tap targets ≥ 44 px; forms single-column.
- Accessibility: WCAG 2.1 AA colour contrast, labelled inputs, keyboard-navigable dialogs, visible focus rings.

### 7.3 Flows

1. **Sign up / log in / profile**
   1. Visitor opens `/signup`, enters name, email, password (+ confirm), department, start date.
   2. On success → `/dashboard` with a welcome toast. On `409` → inline email error.
   3. `/login` → on success go to `next` param or `/dashboard`.
   4. `/profile` → edit name/department/start date → Save → toast; "Change password" section with current/new/confirm.
2. **Task log**
   1. `/tasks` shows filter bar (date range, category, status, priority) and list; filters sync to URL.
   2. "New task" → form pre-filled with today's date, status `TODO`, priority `MEDIUM` → Save → toast, return to list.
   3. Row actions: quick status change (dropdown), Edit, Delete (confirmation dialog).
3. **Issue log**
   1. `/issues` with status/severity chips and date range.
   2. "Log issue" form; selecting status `RESOLVED` reveals and requires "Resolution notes".
   3. "Resolve" row action opens a modal with only the resolution notes field.
4. **Feedback notes**
   1. `/feedback` list with coloured type chips (Positive = green, Suggestion = blue, Concern = amber); filter by type and date.
   2. "Add feedback" form: date, subject, type (segmented control), details.
5. **Additional notes**
   1. `/notes` journal list with tag chips; filters: tag, date range, text search.
   2. Editor: date, title, Markdown content with preview tab, tag input (chips). Drafts autosave to `localStorage` and are cleared on save.
6. **Dashboard**
   1. Range selector defaults to _All time_; presets _This week_, _Last 30 days_, _All time_, _Custom range_ (date pickers).
   2. Cards: counts per type; task completion progress bar; open issues by severity; recent entries list (click → detail).
   3. Manager/Admin: recruit selector ("All my recruits" / "All recruits" or a specific recruit).
7. **Manager review**
   1. `/recruits` table/cards with summary metrics; search by name.
   2. Click recruit → tabbed read-only views with the same filters as the recruit.
   3. "Generate report" → `/reports?ownerId=<id>`.
8. **Reports**
   1. Select recruit (M/Ad only), date range (same presets; _All time_ resolves to owner's start date → today, capped at 366 days), type, and _Include notes_ (visible only for Combined, unchecked by default).
   2. "Preview" shows summary and first rows per section.
   3. "Download PDF" / "Download CSV" → file download with loading state; errors shown as toast.
9. **Admin user management**
   1. `/admin/users` table with search and filters (role, active, manager, unassigned).
   2. `/admin/users/:id` → edit role, department, start date, manager (dropdown of active managers; disabled unless role is Recruit) → Save.
   3. Deactivate / Reactivate button with confirmation describing the effect.

---

## 8. Validation Rules

Shared Zod schemas in `packages/shared` are used by React Hook Form on the client (validate on blur and submit)
and by the API validation pipe on the server (authoritative). Server additionally enforces uniqueness, scope and
state rules. All strings are trimmed; body size limit 1 MB.

### 8.1 Auth & profile

| Field                              | Rules                                                                                                                             |
| ---------------------------------- | --------------------------------------------------------------------------------------------------------------------------------- |
| `email`                            | Required; valid email; ≤ 254 chars; lowercased; unique (server, `409`)                                                            |
| `password` (sign-up, new password) | Required; 12–128 chars; must not equal email; must not be in common-password list (server); `confirmPassword` must match (client) |
| `currentPassword`                  | Required; must verify (server, `400` on field)                                                                                    |
| `newPassword`                      | As `password`; must differ from current                                                                                           |
| `name`                             | Required; 1–100 chars                                                                                                             |
| `department`                       | Required; 2–100 chars                                                                                                             |
| `startDate`                        | Required; valid `YYYY-MM-DD`; between today − 1 year and today + 6 months                                                         |
| Login                              | Both fields required; generic error on failure; 5 failures / 15 min per email or IP → `429`                                       |

### 8.2 Entries

Common: `date` required, valid `YYYY-MM-DD`, not in the future (server allows +1 day tolerance for timezones), not earlier than owner's `startDate` − 30 days.

| Form     | Field rules                                                                                                                                                                            |
| -------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Task     | `title` 3–120; `description` ≤ 2000 (optional); `category` ∈ `TaskCategory`; `status` ∈ `TaskStatus`; `priority` ∈ `Priority`                                                          |
| Issue    | `title` 3–120; `description` 10–2000; `severity` ∈ `IssueSeverity`; `status` ∈ `IssueStatus`; `resolutionNotes` 10–2000 **required if `status = RESOLVED`**, otherwise optional ≤ 2000 |
| Feedback | `subject` 3–120; `type` ∈ `FeedbackType`; `details` 10–2000                                                                                                                            |
| Note     | `title` 1–120; `content` 1–10 000; `tags` ≤ 10 items, each 1–30 chars matching `^[a-z0-9-]+$` (lowercased client-side), unique                                                         |

### 8.3 Admin user edit

| Field                     | Rules                                                                                                      |
| ------------------------- | ---------------------------------------------------------------------------------------------------------- |
| `role`                    | ∈ `Role`; cannot demote the last active admin (`422`)                                                      |
| `managerId`               | Nullable uuid; only when resulting role is `RECRUIT`; must reference an active `MANAGER`; ≠ target user id |
| `isActive`                | Boolean; admin cannot deactivate self; cannot deactivate last active admin (`422`)                         |
| `department`, `startDate` | As §8.1                                                                                                    |

### 8.4 Filters & pagination

| Param        | Rules                                                  |
| ------------ | ------------------------------------------------------ |
| `from`, `to` | Optional valid dates; if both present `from ≤ to`      |
| Enum filters | Each comma-separated value must be a valid enum member |
| `page`       | Integer ≥ 1 (default 1)                                |
| `pageSize`   | Integer 1–100 (default 20)                             |
| `sort`       | Must be in the resource's allow-list                   |
| `q`, `tag`   | ≤ 50 chars                                             |
| `ownerId`    | Valid uuid; must be in scope (`404` otherwise)         |

Invalid query params return `400` (never silently ignored or coerced).

### 8.5 Dashboard & report date range

| Rule                                     | Dashboard               | Report                          |
| ---------------------------------------- | ----------------------- | ------------------------------- |
| `from` / `to` required                   | No (omitted = all time) | Yes                             |
| `from ≤ to`                              | ✓                       | ✓                               |
| `to ≤ today`                             | ✓                       | ✓                               |
| Max span                                 | —                       | 366 days (`400`, field `to`)    |
| `type` ∈ `ReportType`                    | —                       | ✓                               |
| `format` ∈ `ReportFormat`                | —                       | ✓                               |
| `includeNotes` only with `type=combined` | —                       | ✓                               |
| `ownerId` required for M/Ad              | —                       | ✓                               |
| Rate limit                               | —                       | 10 exports / min / user (`429`) |

### 8.6 Client UX

- Inline field errors; server `details[]` mapped to fields by name.
- Character counters on text fields > 120 chars.
- Submit disabled and spinner shown while pending; double-submit prevented.
- "Unsaved changes" prompt when navigating away from a dirty form.
- Date pickers disable future dates and invalid ranges; custom range picker enforces `from ≤ to`.

---

## 9. Decision Log

| #   | Question                                          | Decision                                                                                                            |
| --- | ------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| 1   | Can users choose a role at sign-up?               | No. Self sign-up always creates a `RECRUIT`. Initial Admin, a sample Manager and a sample Recruit are seeded (§10). |
| 2   | Can Managers see Feedback notes (incl. Concerns)? | Yes — Managers see all feedback of their assigned recruits. No anonymity flag in MVP.                               |
| 3   | Do Combined reports include Additional Notes?     | Optional via an **Include notes** checkbox, off by default.                                                         |
| 4   | Can Recruits download their own reports?          | Yes.                                                                                                                |
| 5   | Task categories: fixed or admin-managed?          | Fixed enum for MVP: Training, Setup, Documentation, Meeting, Shadowing, Project Work, Other.                        |
| 6   | Dashboard default range?                          | All time, with presets This week, Last 30 days, All time, Custom range.                                             |

---

## 10. Seed Data

`pnpm db:seed` (idempotent; upserts by email). Passwords come from env vars with dev defaults documented in `.env.example`; never used in production.

| User                                     | Role      | Department  | Start date               | Manager     |
| ---------------------------------------- | --------- | ----------- | ------------------------ | ----------- |
| Admin User — `admin@onboarding.local`    | `ADMIN`   | People Ops  | 2024-01-15               | —           |
| Maya Perera — `manager@onboarding.local` | `MANAGER` | Engineering | 2023-06-01               | —           |
| Nimal Silva — `recruit@onboarding.local` | `RECRUIT` | Engineering | 30 days before seed date | Maya Perera |

Sample entries for the recruit, spread across the last 30 days (relative to seed date) so dashboard presets and reports show realistic data:

- **~20 tasks** covering every category, status and priority (≈ 60% `DONE`), e.g. "Set up laptop and VPN" (Setup, Done, High), "Complete security awareness training" (Training, Done, High), "Shadow on-call engineer" (Shadowing, In progress, Medium), "Fix first good-first-issue bug" (Project Work, To do, Medium).
- **~6 issues** across severities, with 2–3 `RESOLVED` including resolution notes, e.g. "No access to staging database" (High, Resolved), "Outdated README build steps" (Low, Open).
- **~5 feedback notes** mixing types, e.g. "Buddy system was very helpful" (Positive), "Add a glossary of internal acronyms" (Suggestion), "Too many meetings in week one" (Concern).
- **~8 notes** with tags such as `architecture`, `team`, `tooling`, `til`.

---

## 11. Step 3 — Suggested Extensions

Ranked by user value relative to implementation effort (requirement: implement at least two).

| Rank | Feature                                                                                                                                  | Value  | Effort      | Notes                                                                  |
| ---- | ---------------------------------------------------------------------------------------------------------------------------------------- | ------ | ----------- | ---------------------------------------------------------------------- |
| 1    | **Global search** across tasks, issues, feedback and notes                                                                               | High   | Low         | Postgres full-text (`tsvector`) + `GET /search?q=`; ⌘K command palette |
| 2    | **Dashboard charts** — tasks completed per week, issues by severity over time, feedback by type                                          | High   | Low         | Recharts; small `GET /dashboard/trends` endpoint                       |
| 3    | **Manager team dashboard** — compare recruits; flag inactivity > 5 working days, open HIGH/CRITICAL issue > 3 days, new Concern feedback | High   | Medium      | Builds on `RecruitSummary`                                             |
| 4    | **Onboarding checklists** — admin-defined 30/60/90-day templates assigned to recruits as tasks with due dates                            | High   | Medium–High | New `ChecklistTemplate` / `ChecklistItem` models                       |
| 5    | **Manager comments** on recruit entries                                                                                                  | Medium | Medium      | Threaded `Comment` model; relaxes manager read-only rule               |
| 6    | **Email reminders & weekly digest**                                                                                                      | Medium | Medium      | Job queue + SMTP provider                                              |

Recommended: **1 + 2** to satisfy Step 3 quickly, then **3** if time allows.
