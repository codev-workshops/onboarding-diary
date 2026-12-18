# Onboarding Diary — Specification & Implementation Plan (v0.1, for review)

Source: `Onboarding_Diary_App_Requirements.pdf`. Items marked **[A-n]** are assumptions that resolve gaps/ambiguities (see §13). Nothing here is implemented yet.

---

## 1. Scope & Architecture

**Goal:** A responsive web app where new recruits keep an onboarding diary (tasks, issues, feedback, notes), managers review their recruits' entries and download reports, and admins manage users.

| Layer | Choice | Notes |
|---|---|---|
| Frontend | React 19 + TypeScript + Vite + Tailwind CSS v4 + React Router | No state library; React context for auth, `fetch` wrapper for API |
| Backend | ASP.NET Core Web API on **.NET 10 (LTS)** with controllers | .NET 8 support ended Nov 2026 |
| Data | SQLite + EF Core 10 | `EnsureCreated()` + opt-in demo seed for the time-box; migrations later |
| Auth | JWT bearer (HS256), role claims, `PasswordHasher<T>` (PBKDF2) | No ASP.NET Identity tables — keeps schema small |
| PDF | QuestPDF (Community licence) | Fluent API, no HTML rendering |
| CSV | Hand-written RFC 4180 writer (~30 lines) | No dependency |
| UI design system | Repo's `devin_context/design-system` (tokens + Button/Input/Dropdown specs) | Mandatory for all frontend code (§7.1) |
| Tests | xUnit + `WebApplicationFactory` + SQLite in-memory; Vitest + React Testing Library | |

**Repository layout (monorepo)**
```
onboarding-diary/
  backend/
    OnboardingDiary.Api/
      Program.cs                 # DI, auth, CORS, ProblemDetails, rate limiting, seed
      Data/AppDbContext.cs, Data/Seed.cs
      Entities/                  # User, TaskEntry, Issue, Feedback, Note, enums
      Dtos/                      # request/response records + validation attributes
      Controllers/               # Auth, Profile, Users, Tasks, Issues, Feedback, Notes, Dashboard, Reports
      Services/                  # TokenService, AccessService (who-can-see-whom), ReportService (CSV/PDF)
    OnboardingDiary.Tests/
  frontend/
    src/api/ (client.ts, types.ts)  src/auth/ (AuthContext, ProtectedRoute)
    src/pages/ (Login, Register, Dashboard, Tasks, Issues, Feedback, Notes, Reports, Profile, AdminUsers)
    src/components/ (Button, Input, Dropdown, Layout, EntryTable, EntryFormModal, FilterBar, RecruitPicker, Badge, Toast)
  devin_context/design-system/   # existing: STYLE_GUIDE.md, tokens.css/json, component specs
  docs/SPECIFICATION.md
  README.md
```
Vite dev server proxies `/api` → backend, so no CORS is needed in development.

---

## 2. User Roles & Permissions

| Capability | Recruit | Manager | Admin |
|---|---|---|---|
| Sign up (self-service) | ✔ (every sign-up after the first) [A-1] | — (created/promoted by Admin) | ✔ only the **first** sign-up; later Admins created/promoted by an Admin (§9.1) |
| View/edit own profile (name, department, start date) | ✔ | ✔ | ✔ |
| Create / edit / delete own tasks, issues, feedback, notes | ✔ | ✘ [A-4] | ✘ [A-4] |
| View tasks, issues, feedback of a recruit | Own only | Recruits assigned to them [A-2] | All |
| View notes of a recruit | Own only | Assigned recruits (read-only) [A-3] | All |
| Dashboard | Own | Per assigned recruit (picker) | Any recruit (picker) |
| Generate PDF/CSV reports | Own [A-11] | Assigned recruits | Any recruit |
| List users | ✘ | Own recruits only | All |
| Create user, change role, assign manager, deactivate | ✘ | ✘ | ✔ |

Enforcement is server-side in one place (`AccessService.CanView(currentUser, recruitId, entryKind)`); the UI only hides what the user can't do.

---

## 3. Functional Requirements

**FR-1 Authentication & Profile**
- FR-1.1 Register with email, password, full name, department, start date → auto-login. The very first account in an empty database becomes **Admin**; every later sign-up becomes **Recruit**.
- FR-1.2 Login with email + password → JWT (8 h) and user profile.
- FR-1.3 Logout clears the token client-side.
- FR-1.4 View and update own profile (name, department, start date). Email and role are read-only for the user.
- FR-1.5 Deactivated users cannot log in; existing tokens are rejected (checked on token validation).
- FR-1.6 Admin onboarding: only the first sign-up becomes Admin; further Admins are created or promoted by an existing Admin (§9.1). All roles use the same login page.

**FR-2 Task Log** — CRUD on own tasks. Fields: date, title, description, category, status, priority, optional due date (on or after the task date). Filter by date range, category, status, due (Overdue, Due today, Due in next 7 days, No due date). A task is overdue when its due date is before the user's local today and it isn't Completed; overdue tasks are highlighted in red with an Overdue badge. Sorted by date desc, then created desc.

**FR-3 Issue Log** — CRUD on own issues. Fields: date, title, description, severity, status, priority (`P1` highest to `P4` lowest, default `P3`), resolution notes. Filter by status, severity, priority (and date range). Resolution notes required when status is Resolved or Closed [A-17].

**FR-4 Feedback** — CRUD on own feedback. Fields: date, subject, type (Positive / Suggestion / Concern), details. Filter by type and date range.

**FR-5 Notes** — CRUD on own notes. Fields: date, title, content, tags. Filter by tag and date range. Visible to the owner, the owner's Manager (read-only) and Admins; hidden from everyone else.

**FR-6 Dashboard**
- Counts: tasks (total + by status), issues (total, open = Open + InProgress), feedback, notes.
- Task completion progress = Completed ÷ total tasks (0 % when no tasks), shown as a progress bar.
- Open issues list (top 5, by severity desc then date desc).
- Recent entries across all categories (top 10 by date/created desc).
- Manager/Admin pick a recruit to view.

**FR-7 Reports**
- Inputs: recruit, report type (Tasks / Issues / Feedback / Combined), from-date, to-date (inclusive), format (PDF / CSV).
- Output: downloadable file. Combined = tasks + issues + feedback (notes excluded) [A-10].

**FR-8 User Administration (Admin)**
- List/search users; create user with any role; edit name, department, start date, role, manager, active flag.
- Assign a Manager to each Recruit (one manager per recruit) [A-2].

**FR-9 Non-functional**
- Responsive (≥ 360 px wide): sidebar collapses to a top menu; tables scroll horizontally.
- Data persisted in SQLite file `onboarding.db`.
- API p95 < 300 ms for lists of a few hundred rows (no paging in v1) [A-15].

---

## 4. User Stories & Acceptance Criteria

**US-1 Register (Recruit)** — *As a new recruit, I want to sign up so I can start my diary.*
- Given valid details, when I submit, then my account is created as Recruit and I land on the dashboard.
- Given the database has no users, when the first person signs up, then that account is created as **Admin**.
- Given an email already registered (case-insensitive), then I see "Email is already registered" (409).
- Given a weak password, then I see the password rule under the field and nothing is submitted.

**US-2 Login** — *As any user, I want to log in so I can access my data.*
- Valid credentials → dashboard for my role. Invalid → "Invalid email or password" (no hint which is wrong).
- Deactivated account → "Account is deactivated".
- More than 10 attempts/minute from one IP → 429.

**US-3 Edit profile** — Changes to name/department/start date are saved and shown in the header immediately; email/role are read-only.

**US-4 Log a task** — *As a recruit, I want to log daily tasks.*
- Form defaults: date = today, status = NotStarted, priority = Medium.
- Title required (≤150); invalid input shows inline errors; saved task appears at top of list.
- I can edit and delete (with confirmation) my tasks.
- Filtering by date range, category, status updates the list; "Clear filters" resets.

**US-5 Log an issue** — Same CRUD behaviour; severity default Medium, status default Open; changing to Resolved/Closed requires resolution notes; filter by status/severity.

**US-6 Submit feedback** — Type must be one of Positive/Suggestion/Concern; details required; appears in feedback list with a coloured type badge.

**US-7 Keep notes** — Title + content required; tags entered as comma-separated chips; clicking a tag filters notes by that tag.

**US-8 Dashboard (Recruit)** — Shows counts, completion %, open issues, 10 recent entries; each item links to its list page.

**US-9 Review a recruit (Manager)** — *As a manager, I want to view my recruits' entries.*
- Recruit picker lists only my assigned recruits; lists are read-only (no create/edit/delete buttons).
- Requesting a non-assigned recruit's data via the API returns 404.
- Notes of assigned recruits are visible read-only; notes of other recruits are not.

**US-10 Generate report (Manager/Recruit/Admin)**
- Choose recruit (Manager/Admin), type, date range, format → file downloads named `onboarding_<recruit>_<type>_<from>_<to>.<ext>`.
- From > To or range > 366 days → validation error, no download.
- Empty range → file still generated with "No entries in this period".

**US-11 Manage users (Admin)**
- Can create a user with any role and assign a recruit's manager (only users with role Manager are selectable).
- Can deactivate/reactivate a user; cannot deactivate or demote themselves.
- Changing a Manager to another role un-assigns their recruits (ManagerId set to null).

---

## 5. Database Schema

All tables have `Id INTEGER PK AUTOINCREMENT`. Enums stored as strings (readable DB, safe to reorder). Dates are calendar dates (`DateOnly`, stored `TEXT yyyy-MM-dd`); timestamps are UTC [A-8].

**Users**
| Column | Type | Constraints |
|---|---|---|
| Email | TEXT(254) | required, unique, stored lower-case |
| PasswordHash | TEXT | required |
| FullName | TEXT(100) | required |
| Role | TEXT | `Recruit` \| `Manager` \| `Admin` |
| Department | TEXT(100) | required [A-14] |
| StartDate | DATE | required |
| ManagerId | INTEGER NULL | FK → Users.Id, ON DELETE SET NULL; must reference a Manager |
| IsActive | BOOLEAN | default true |
| CreatedAt | DATETIME | UTC |

**TaskEntries** (named to avoid clashing with `System.Threading.Tasks.Task`)
| Column | Type | Constraints |
|---|---|---|
| UserId | INTEGER | FK → Users.Id, ON DELETE CASCADE |
| Date | DATE | required |
| Title | TEXT(150) | required |
| Description | TEXT(2000) | optional |
| Category | TEXT | `Training` \| `Setup` \| `Meeting` \| `Documentation` \| `Development` \| `Other` [A-6] |
| Status | TEXT | `NotStarted` \| `InProgress` \| `Completed` \| `Blocked` |
| Priority | TEXT | `Low` \| `Medium` \| `High` |
| DueDate | DATE | optional, ≥ Date |
| CreatedAt, UpdatedAt | DATETIME | UTC |

**Issues** — UserId, Date, Title(150, req), Description(2000, req), Severity (`Low`\|`Medium`\|`High`\|`Critical`), Status (`Open`\|`InProgress`\|`Resolved`\|`Closed`), Priority (`P1`\|`P2`\|`P3`\|`P4`, default `P3`), ResolutionNotes(2000, req if Resolved/Closed), CreatedAt, UpdatedAt.

**Feedback** — UserId, Date, Subject(150, req), Type (`Positive`\|`Suggestion`\|`Concern`), Details(4000, req), CreatedAt, UpdatedAt.

**Notes** — UserId, Date, Title(150, req), Content(10000, req), Tags (TEXT(400), normalized comma-separated lower-case, e.g. `"hr,laptop"`) [A-7], CreatedAt, UpdatedAt.

**Indexes:** `Users(Email)` unique; `Users(ManagerId)`; `(UserId, Date)` on each entry table.

```mermaid
erDiagram
  USERS ||--o{ USERS : "manages (ManagerId)"
  USERS ||--o{ TASK_ENTRIES : logs
  USERS ||--o{ ISSUES : logs
  USERS ||--o{ FEEDBACK : submits
  USERS ||--o{ NOTES : writes
```

**Admin bootstrap:** first sign-up becomes Admin (§9.1).

**Demo seed (opt-in, `Seed:Demo=true`, Development only; off by default so the first-sign-up rule applies):** `admin@demo.local`, `manager@demo.local`, `recruit@demo.local` (password `Passw0rd!`), recruit assigned to manager, ~5 sample entries per type.

---

## 6. API Endpoints

Base path `/api`. JSON, camelCase, enums as strings, dates `yyyy-MM-dd`. All endpoints except register/login require `Authorization: Bearer <jwt>`. Errors use RFC 7807 ProblemDetails (§8).

### 6.1 Auth & Profile
| Method | Path | Role | Request | Response |
|---|---|---|---|---|
| POST | `/auth/register` | anonymous | `RegisterRequest` | 201 `AuthResponse` · 400 · 409 |
| POST | `/auth/login` | anonymous | `{ email, password }` | 200 `AuthResponse` · 401 · 403 (deactivated) · 429 |
| GET | `/profile` | any | — | 200 `UserDto` |
| PUT | `/profile` | any | `{ fullName, department, startDate }` | 200 `UserDto` · 400 |

```jsonc
// RegisterRequest
{ "email": "jane@acme.com", "password": "Secret123", "fullName": "Jane Doe",
  "department": "Engineering", "startDate": "2026-12-01" }
// AuthResponse
{ "token": "eyJ...", "expiresAt": "2026-12-18T05:00:00Z", "user": UserDto }
// UserDto
{ "id": 3, "email": "jane@acme.com", "fullName": "Jane Doe", "role": "Recruit",
  "department": "Engineering", "startDate": "2026-12-01",
  "managerId": 2, "managerName": "Sam Lee", "isActive": true }
```

### 6.2 Users
| Method | Path | Role | Notes |
|---|---|---|---|
| GET | `/users?role=&search=` | Manager, Admin | Manager: only own recruits. Admin: all |
| GET | `/users/{id}` | Manager (own recruits), Admin | 404 otherwise |
| POST | `/users` | Admin | `{ email, password, fullName, department, startDate, role, managerId? }` → 201 `UserDto` |
| PUT | `/users/{id}` | Admin | `{ fullName, department, startDate, role, managerId?, isActive }` → 200 `UserDto` |

No DELETE for users — deactivate instead (preserves report history) [A-9].

### 6.3 Diary entries (same pattern for 4 resources)
| Method | Path | Role | Response |
|---|---|---|---|
| GET | `/{resource}?recruitId=&from=&to=&…filters` | Recruit (own; `recruitId` ignored), Manager/Admin (`recruitId` required) | 200 `Dto[]` |
| GET | `/{resource}/{id}` | viewer per §2 | 200 · 404 |
| POST | `/{resource}` | Recruit | 201 `Dto` + `Location` · 400 |
| PUT | `/{resource}/{id}` | owner Recruit | 200 `Dto` · 400 · 404 |
| DELETE | `/{resource}/{id}` | owner Recruit | 204 · 404 |

| Resource | Extra filters | Request body (POST/PUT) |
|---|---|---|
| `tasks` | `category`, `status`, `due` (`Overdue`\|`Today`\|`Next7Days`\|`NoDueDate`), `today` (client's local date for `due`; defaults to UTC today) | `{ date, title, description?, category, status, priority, dueDate? }` |
| `issues` | `status`, `severity`, `priority` | `{ date, title, description, severity, status, priority?, resolutionNotes? }` (`priority` omitted: `P3` on create, unchanged on update) |
| `feedback` | `type` | `{ date, subject, type, details }` |
| `notes` | `tag` | `{ date, title, content, tags: string[] }` |

Response DTO = request fields + `id`, `userId`, `createdAt`, `updatedAt`. Example:
```json
{ "id": 12, "userId": 3, "date": "2026-12-15", "title": "Set up laptop",
  "description": "Install IDE and VPN", "category": "Setup", "status": "Completed",
  "priority": "High", "createdAt": "2026-12-15T09:12:00Z", "updatedAt": "2026-12-15T11:40:00Z" }
```

### 6.4 Dashboard
`GET /dashboard?recruitId=` (recruitId required for Manager/Admin)
```json
{ "recruit": { "id": 3, "fullName": "Jane Doe" },
  "tasks":    { "total": 20, "byStatus": { "NotStarted": 3, "InProgress": 4, "Completed": 12, "Blocked": 1 } },
  "taskCompletionPercent": 60,
  "issues":   { "total": 6, "open": 2, "bySeverity": { "Low": 1, "Medium": 3, "High": 2, "Critical": 0 } },
  "feedbackCount": 4,
  "notesCount": 7,
  "openIssues":    [ { "id": 5, "date": "2026-12-14", "title": "No VPN access", "severity": "High", "status": "Open" } ],
  "recentEntries": [ { "kind": "Task", "id": 12, "date": "2026-12-15", "title": "Set up laptop", "status": "Completed" } ] }
```

### 6.5 Reports
`GET /reports?recruitId=&type=Tasks|Issues|Feedback|Combined&from=yyyy-MM-dd&to=yyyy-MM-dd&format=pdf|csv`
- 200 with `Content-Type: application/pdf` or `text/csv; charset=utf-8` and `Content-Disposition: attachment; filename="onboarding_jane-doe_combined_2026-12-01_2026-12-15.pdf"`.
- 400 for invalid type/format/dates; 404 for recruit not visible to caller.
- Frontend downloads via `fetch` → `Blob` → object URL (needed because of the bearer header).

---

## 7. UI Screens & Navigation

| Route | Screen | Roles |
|---|---|---|
| `/login`, `/register` | Centered card forms; link between them | anonymous |
| `/` | Dashboard: 4 stat cards, completion progress bar, open-issues list, recent-entries list | all |
| `/tasks` | Filter bar (from/to, category, status, due) + table (date, title, category, status badge, priority, due date with Overdue highlight) + "New task" → modal form; row actions Edit/Delete | all (write: Recruit) |
| `/issues` | Filters (status, severity, priority, dates) + table with priority badge + modal; resolution notes field appears when status is Resolved/Closed | all (write: Recruit) |
| `/feedback` | Filters (type, dates) + card list with type badge + modal | all (write: Recruit) |
| `/notes` | Tag filter + card grid (title, date, excerpt, tag chips) + modal | all (write: Recruit) |
| `/reports` | Form: recruit (Manager/Admin), type, from, to, format → "Download" | all |
| `/profile` | Edit name, department, start date; read-only email/role/manager | all |
| `/admin/users` | Users table (name, email, role, department, manager, active) + Create/Edit modal | Admin |
| `*` | 404 page | — |

**Layout:** left sidebar (Dashboard, Tasks, Issues, Feedback, Notes, Reports, [Users]) + header with user name, role badge, Logout. For Manager/Admin, a **Recruit picker** in the header sets the "viewing" recruit (persisted in `localStorage`) and drives Dashboard and all list pages, which then render read-only. On < 768 px the sidebar becomes a hamburger menu.

### 7.1 Design system (from `devin_context/design-system`, already in the repo)
- `frontend/src/index.css` imports `devin_context/design-system/tokens.css`; Tailwind v4 `@theme` maps the CSS variables to utilities (e.g. `bg-primary`, `text-muted`, `rounded-md`, `shadow-hover`). **No raw hex, font size, radius or shadow in components** — tokens only; missing tokens are added to `tokens.json`/`tokens.css` in the same PR.
- Font: Open Sans; only the five type steps (20/16/14/12/10 px).
- Shared components built to the specs in `components/`, with all states (default, hover, focus ring, active, disabled, error):
  - `Button` — Primary (one per view), Primary rounded (e.g. "+ New task"), Secondary (only on primary surfaces), Tertiary (neutral actions, e.g. Cancel, filters), Quaternary/danger (Delete only).
  - `Input` — required `label`, `error`/`hint`, `aria-invalid` + `aria-describedby`; validate on blur and submit. Also used for textarea/date.
  - `Dropdown` — custom accessible listbox (keyboard navigation) for all enum fields, filters and the Recruit picker.
- Pages use `surface-muted` background with white `surface` cards; status/severity badges use palette colours only.
- Verification: `npm run lint` and `npm run build` after each component; visual check against `reference/uidesigndaily-day-805-style-guide.png`.

**Flows**
```mermaid
flowchart LR
  A[Login] -->|success| D[Dashboard]
  R[Register] -->|success| D
  A <--> R
  D --> T[Tasks] & I[Issues] & F[Feedback] & N[Notes] & P[Reports] & U[Admin: Users]
  T -->|New/Edit| M[Modal form] -->|Save| T
  P -->|Download| X[(PDF/CSV file)]
  any[Any page] -->|401| A
```
- Unauthenticated access to a protected route → `/login?returnTo=…`; after login, redirect back.
- Route guard by role → unauthorized role sees "You don't have access to this page".
- After create/edit: close modal, refresh list, success toast. Delete: confirm dialog, then toast.

---

## 8. Validation & Error Handling

### 8.1 Validation rules (enforced on server with DataAnnotations/`IValidatableObject`; mirrored on client for UX)
| Field | Rule |
|---|---|
| email | required, valid format, ≤254, unique (case-insensitive) |
| password | 8–100 chars, ≥1 letter and ≥1 digit |
| fullName | required, trimmed, 2–100 |
| department | required, ≤100 |
| startDate | required, valid date, 1950-01-01 to 1 year ahead (past dates are open so existing staff and long-standing accounts stay editable) |
| entry `date` | required; not in the future for issues/feedback/notes; tasks may be up to 30 days ahead (planned work) [A-18] |
| title / subject | required, trimmed, 1–150 |
| description (task) | optional, ≤2000 |
| description (issue) | required, ≤2000 |
| details (feedback) | required, ≤4000 |
| content (note) | required, ≤10000 |
| enum fields | must be one of the listed values (invalid string → 400) |
| resolutionNotes | required when issue status is Resolved/Closed, ≤2000 |
| tags | ≤10 tags, each 1–30 chars `[a-z0-9-]` after trim/lower-case; duplicates removed |
| role / managerId (admin) | role ∈ enum; managerId only for Recruits and must reference an active Manager |
| report `from`/`to` | both required, from ≤ to, range ≤ 366 days |
| query filters | invalid enum/date values → 400 (not silently ignored) |

### 8.2 Server error contract
| Status | When | Body |
|---|---|---|
| 400 | Validation failure | `ValidationProblemDetails` `{ title, status, errors: { "title": ["Title is required."] } }` |
| 401 | Missing/expired/invalid token, bad credentials | ProblemDetails |
| 403 | Authenticated but role not allowed (e.g. Manager POSTs a task); deactivated at login | ProblemDetails |
| 404 | Resource not found **or not visible to caller** (avoids ID enumeration) | ProblemDetails |
| 409 | Duplicate email | ProblemDetails |
| 429 | Login rate limit | ProblemDetails |
| 500 | Unhandled — global handler logs details, returns generic message with `traceId` | ProblemDetails |

### 8.3 Client handling
- Single `apiFetch()` wrapper: attaches token, parses ProblemDetails, throws typed `ApiError`.
- 400 → map `errors` to inline field messages; 401 → clear token, redirect to login with "Session expired"; 403/404/409/500 → toast with server `title`; network failure → "Can't reach server" banner.
- Forms disable the submit button while saving; loading skeleton/spinner on lists; empty states ("No tasks yet — add your first one").

---

## 9. Authentication & Authorization

### 9.1 Admin provisioning
- **First sign-up becomes Admin [A-1]:** `/auth/register` has no `role` field. Inside a serializable transaction it checks whether any user exists; if none, the new user gets role **Admin**, otherwise **Recruit**. The transaction prevents two simultaneous first sign-ups from both becoming Admin.
- **Deployment risk:** whoever reaches a freshly deployed, empty instance first becomes Admin. Mitigation: the deployer signs up immediately after deployment (documented in README); the API logs a warning at startup while the user table is empty.
- **Additional Admins:** an existing Admin creates a user with role Admin, or promotes an existing user, on `/admin/users` (`POST /users`, `PUT /users/{id}`).
- **Lock-out protection:** an Admin cannot deactivate or demote themselves, so at least one active Admin always remains [A-20].
- **Login:** Admins use the normal `/login` page; the JWT `role` claim unlocks the Users menu.

### 9.2 Tokens and enforcement
- **Password storage:** `PasswordHasher<User>` (PBKDF2-HMAC-SHA512, salted, ASP.NET default iterations).
- **JWT:** HS256, signing key from configuration (`Jwt:Key`, ≥32 bytes, via env var / user-secrets — never committed), issuer/audience validated, lifetime 8 h, clock skew 1 min. Claims: `sub` (user id), `email`, `name`, `role`.
- **No refresh tokens** in v1; user re-logs after 8 h [A-19]. Role changes take effect on next login (and deactivation immediately, via an `OnTokenValidated` check of `IsActive`).
- **Authorization layers:**
  1. Global fallback policy: authenticated user required.
  2. `[Authorize(Roles = "...")]` on controllers/actions (e.g. POST entries → Recruit; `/users` writes → Admin).
  3. Data-scope check in `AccessService`: every entry query is filtered by `UserId` the caller may see (own / assigned recruits / all). Ownership check on update/delete (`entry.UserId == currentUserId`).
- **Client:** token in `localStorage` (simple; XSS risk mitigated by React escaping and no `dangerouslySetInnerHTML`) [A-19]. `AuthContext` exposes `user`, `login`, `logout`, `hasRole`.

---

## 10. PDF & CSV Report Generation

`ReportService.Build(recruit, type, from, to)` loads data once into a `ReportData` model; two writers render it.

**CSV**
- UTF-8 with BOM (Excel-friendly), CRLF line endings, RFC 4180 quoting (quote fields containing `,` `"` CR/LF; double inner quotes).
- **Formula-injection guard:** prefix `'` to values starting with `=`, `+`, `-`, `@`, tab or CR.
- Single-type columns:
  - Tasks: `Date,Title,Description,Category,Status,Priority`
  - Issues: `Date,Title,Description,Severity,Status,ResolutionNotes`
  - Feedback: `Date,Subject,Type,Details`
- Combined: one file with unified columns `EntryType,Date,Title,Details,Category/Type,Status,Priority/Severity,ResolutionNotes`, sorted by date.

**PDF (QuestPDF, A4 portrait)**
- Header: "Onboarding Diary Report", recruit name, department, manager, period, generated-at (UTC) and generated-by.
- Summary block: counts per type, task completion %, open issues.
- One section per included type with a table (same columns as CSV; long text wraps).
- Footer: "Page x of y". Empty sections show "No entries in this period".
- Library: QuestPDF (decided), configured with `QuestPDF.Settings.License = LicenseType.Community`.

---

## 11. Testing Strategy

| Level | Tool | What | Target |
|---|---|---|---|
| API integration (primary) | xUnit + `WebApplicationFactory` + SQLite in-memory | Register/login/duplicate/deactivated; first sign-up becomes Admin and the second becomes Recruit; role escalation blocked (register ignores `role`); recruit CRUD + each filter; **access matrix**: recruit A ↛ recruit B (404), manager ↛ non-assigned recruit (404), manager cannot write (403), can read assigned recruits' notes; admin user management rules; validation 400s with field keys; report endpoint returns `%PDF` bytes / CSV headers; date-range validation | ~25 tests |
| Unit | xUnit | CSV escaping & formula guard, completion %, tag normalisation | ~8 tests |
| Frontend | Vitest + RTL | Login form validation, `ProtectedRoute` role redirect, `apiFetch` 401 handling | ~4 tests |
| Static | `tsc --noEmit`, ESLint, `dotnet build -warnaserror` | Type safety | CI-ready |
| End-to-end smoke | Manual/recorded browser run | Recruit logs entries → Manager views & downloads PDF/CSV → Admin assigns manager | 1 scripted run |

---

## 12. Security Considerations

- **Broken access control (IDOR):** all queries scoped by caller; 404 for others' IDs; tests cover the matrix.
- **Mass assignment / privilege escalation:** explicit request DTOs; `role`, `userId`, `isActive` never bound from recruit-facing endpoints.
- **Credentials:** PBKDF2 hashing; generic login errors; login rate limit (built-in `RateLimiter`, 10/min/IP); password policy.
- **Secrets:** JWT key from env/user-secrets; demo seed accounts only in Development and opt-in.
- **Injection:** EF Core parameterised queries; React output escaping; CSV formula guard; PDF built from text, not HTML.
- **Input limits:** max lengths on all fields; request body limit (1 MB); invalid enums rejected.
- **Transport & headers:** HTTPS redirection + HSTS outside Development; `X-Content-Type-Options: nosniff`; CORS restricted to the frontend origin in production.
- **Error leakage:** no stack traces in responses outside Development.
- **Known v1 trade-offs:** token in `localStorage`, no refresh/revocation list, no email verification / password reset, no audit log.

---

## 13. Gaps, Ambiguities & Proposed Resolutions

| # | Gap / ambiguity | Proposed resolution |
|---|---|---|
| A-1 | Can a user pick their role at sign-up? How does the first Admin get in? | **Decided:** first sign-up becomes **Admin**; all later sign-ups are **Recruit**; Admin creates/promotes Managers/Admins (§9.1) |
| A-2 | "Recruits they oversee" — relationship undefined | `Users.ManagerId` (one manager per recruit), set by Admin |
| A-3 | Who sees Additional Notes? | **Decided:** the recruit, their assigned Manager (read-only) and Admins. Not included in reports (requirements list tasks/issues/feedback only) |
| A-4 | Do Managers/Admins keep their own diaries or edit recruits' entries? | No — entries are created/edited only by their Recruit owner; others are read-only |
| A-5 | Is feedback anonymous? | Not in v1 (Manager sees author). Anonymous feedback is a possible extension |
| A-6 | Allowed values for category/status/priority/severity not given | Fixed enums as in §5 |
| A-7 | Tag format | Comma-separated, normalised lower-case, ≤10 per note |
| A-8 | Time zones / time of day | Entries use calendar dates (no time); audit timestamps in UTC |
| A-9 | Delete semantics | Entries: hard delete with confirmation. Users: deactivate only |
| A-10 | "Combined" report content & CSV shape | Tasks + Issues + Feedback; PDF has sections, CSV has unified columns with `EntryType` |
| A-11 | Can recruits generate reports? | Yes, for themselves (low cost, useful) |
| A-12 | Definition of "task completion progress" | Completed ÷ all tasks for the recruit (all time) |
| A-13 | Password reset / email verification | Out of scope v1; Admin can set a new password via user edit |
| A-14 | Department values | Free text (required) |
| A-15 | Pagination | Not in v1 (small data per recruit); add `page/pageSize` later if needed |
| A-16 | Multiple managers per recruit / manager hierarchy | Not supported |
| A-17 | Issue resolution notes | Required when status becomes Resolved/Closed |
| A-18 | Future-dated entries | Tasks up to +30 days (planning); others not in future |
| A-19 | Session length / token storage | 8 h JWT in `localStorage`, no refresh |
| A-20 | Admin acting on own account | Admin cannot deactivate or demote themselves (prevents lock-out) |

**Decisions (confirmed 2026-12-17)** — repo `codev-workshops/onboarding-diary`, branch `dsprasad/main`; A-1 first sign-up is Admin; A-3 notes visible to recruit, their Manager and Admins; PDF via QuestPDF. Other assumptions stand unless changed.

**Suggested extensions (Step 3, not in core scope)** — global search across entries; dashboard charts (tasks by status, issues over time); manager team overview (all recruits' completion % and open issues in one table); onboarding checklist templates assigned by managers; manager comments on issues; anonymous feedback option; dark mode.

---

## 14. Incremental Implementation Plan (≈ 60 min time-box)

Each phase ends in a runnable, committed state.

| Phase | ~Time | Deliverable | Done when |
|---|---|---|---|
| 0. Scaffold | 5 min | Install .NET 10 SDK + Node 22 LTS (not present on the VM); `dotnet new webapi` + xUnit project; `npm create vite` (react-ts) + Tailwind + Router; Vite `/api` proxy; README run instructions | Both apps start; `/api/health` returns 200 through the proxy |
| 1. Data + Auth | 10 min | Entities, `AppDbContext`, demo seed, first-sign-up-Admin rule; `TokenService`; register/login/profile endpoints; JWT + role auth; ProblemDetails; rate limit | Integration tests for register/login/profile pass |
| 2. Entry APIs | 10 min | Tasks/Issues/Feedback/Notes controllers with filters, validation, `AccessService`; Users admin endpoints | Access-matrix + validation tests pass |
| 3. Dashboard + Reports | 7 min | Dashboard endpoint; `ReportService` with CSV + PDF writers | Report tests pass (CSV headers/escaping, `%PDF`) |
| 4. Frontend core | 13 min | Tokens + Tailwind theme; `Button`/`Input`/`Dropdown` per design specs; `apiFetch`, `AuthContext`, `ProtectedRoute`, Layout/sidebar, Login/Register, Dashboard | Can register, log in, see dashboard |
| 5. Frontend features | 10 min | Generic `EntryTable` + `EntryFormModal` reused for 4 entry pages; filters; Recruit picker; Reports page (blob download); Profile; Admin Users | Full flow works for all three roles |
| 6. Verify | 5 min | `dotnet test`, `tsc`, lint, Vitest; manual smoke of the E2E flow; README with first-run (Admin) instructions | All green; PR opened |

**Repository & branching** — repo `codev-workshops/onboarding-diary` is shared with other workshop participants (many branches/PRs exist; `main` holds only a README; `develop` adds the design system). Integration branch `dsprasad/main` created from `develop`; one PR per phase (`devin/<ts>-<phase>`) targeting `dsprasad/main`. Note: a scheduled workflow deletes branches whose last commit is older than 30 days.

**Simplicity choices that keep this inside the time-box:** controllers + EF Core directly (no repository/CQRS layers); `EnsureCreated()` instead of migrations (columns added later are added by the idempotent `SchemaUpgrade` at startup, so existing databases keep their data); one generic table/form component driven by field config for the four entry types; no state-management or UI-component library; no Docker. Risk: one hour is tight for full UI polish — core flows take priority, visual polish and Vitest coverage are the first things to trim if time runs short.
