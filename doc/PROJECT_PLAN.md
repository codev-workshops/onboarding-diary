# Onboarding Diary Application — Project Plan (V1, V2 & V3 Epics & User Stories)

**Status:** Approved (Finalized for Development)  
**Scope:** Part A — V1 Release (delivered). Part B — V2 scope (Sections 6–10). Part C — approved V3 scope (Sections 11–15).  
**Baselines:** [`doc/REQUIREMENTS.md`](./REQUIREMENTS.md) · [`doc/ARCHITECTURE.md`](./ARCHITECTURE.md) · [`doc/UX.md`](./UX.md) · [`doc/ux-prototype.html`](./ux-prototype.html)  
**Branching Strategy:** `feature/rakhitha/<epic-slug>` → PR into `rakhitha/main` *(repository `main` is never modified)*

---

## 1. Executive Summary & Delivery Strategy

This plan decomposes the approved V1 Onboarding Diary product into **10 Epics** (**34 User Stories**, **121 Story Points**) sequenced across **5 incremental Milestones**, so each milestone ships a working, tested vertical slice onto `rakhitha/main`:

| Milestone | Epics Included | Stories | Points | Deliverable / Exit Criteria |
|---|---|---:|---:|---|
| **M1 — Platform & Auth Core** | Epic 0, Epic 1 | 9 | 31 | Monorepo scaffold, Liquibase YAML schema + seeds, JWT + DB `tokens_valid_after` auth, `/login`, `/signup`, `/account`, `PENDING` gate |
| **M2 — Admin & User Governance** | Epic 2 | 3 | 16 | Manage Users (`/admin/users`) with name/email search, Role/Status multi-select pills, pagination, least-reports auto-assign, atomic Manager handover & Last-Admin guard |
| **M3 — Core Diary Logs (Tasks & Issues)** | Epic 3, Epic 4 | 8 | 28 | Task Log & Issue Log tables (pagination, multi-select pills, searchable Recruit autocomplete), dedicated `/tasks/:id` & `/issues/:id` detail pages, state machines, mandatory `resolution_notes`, `@Version` optimistic locking |
| **M4 — Feedback & Additional Notes** | Epic 5, Epic 6 | 6 | 20 | Feedback & Additional Notes tables + `/feedback/:id` & `/notes/:id` detail pages, one-way Submit / Share / Close confirmations, tag normalization & filtering (≤20 tags, ≤30 chars), user-friendly labels (`Shared`, `Private`) |
| **M5 — Dashboard, CSV Reports & QA Sign-Off** | Epic 7, Epic 8, Epic 9 | 8 | 26 | Role-scoped Dashboards (Priority/Severity breakdowns, Admin Pending Accounts card), inline & `/reports` CSV exports with UI-column parity & formula neutralization, full test coverage & release verification |
| **Total (V1)** | **10 Epics** | **34** | **121** | **Production-ready V1 monorepo on `rakhitha/main`** |

```mermaid
flowchart LR
    M1["M1: Platform & Auth\n(Epic 0, Epic 1)"] --> M2["M2: Admin & Handover\n(Epic 2)"]
    M2 --> M3["M3: Tasks & Issues\n(Epic 3, Epic 4)"]
    M2 --> M4["M4: Feedback & Notes\n(Epic 5, Epic 6)"]
    M3 --> M5["M5: Dashboard, CSV & QA\n(Epic 7, Epic 8, Epic 9)"]
    M4 --> M5
```

---

## 2. Universal Definition of Done (DoD)

Every User Story is complete only when **all** of the following are verified:

1. **Architecture Compliance:** Package-by-layer backend (`controller`, `service`, `domain`, `repository`, `dto`, `mapper`, `export`, `security`, `exception`, `config`); zero native SQL; Liquibase YAML only; UUID PKs; `BaseEntity`/`OwnedDiaryEntry` with `@Version` & JPA auditing; single-call `@Transactional(rollbackFor = Exception.class)` write endpoints.
2. **Error & Validation Contract:** Proactive client-side Zod/form validation + server-side Bean Validation and domain exceptions returning human-readable `error.message` via `@RestControllerAdvice`; stale `version` returns `409 OPTIMISTIC_LOCK_CONFLICT`.
3. **Pagination & Filtering:** Every list endpoint supports `Pageable` (`page`, `size` default `20` / max `100`, whitelisted `sort`) returning `PageResponse<T>`, multi-value enum filters, and searchable name/email filters where specified.
4. **UX Fidelity:** Matches `doc/UX.md` and `doc/ux-prototype.html` (MUI light theme, user-friendly labels like `Shared`/`In Progress`/`To Do`, left-aligned multi-select pill filters, 20 rows/page default, clickable detail pages, one-way confirmation modals).
5. **Automated Test Coverage:** Unit + integration + UI tests covering happy paths, invalid inputs, boundary values, guard conditions, state-machine violations, role isolation, optimistic locking, transaction rollback atomicity, and CSV column parity.
6. **Code Hygiene:** `./mvnw test` and `npm test` + `npm run build` pass with zero errors; PR opened from `feature/rakhitha/<epic>` into `rakhitha/main`.

---

## 3. Detailed Epic & User Story Breakdown

### Epic 0 — Foundation, Monorepo & Core Platform (14 pts)
*Branch:* `feature/rakhitha/foundation`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **PLAT-01** | **Monorepo & Build Tooling:** As a developer, I have a working Spring Boot 3.4 (Java 17, Maven Wrapper) backend and React + Vite + MUI v6 + TypeScript frontend in `backend/` and `frontend/`. | 3 | None | **BE:** `pom.xml` (Web, Security, Data JPA, Validation, Liquibase, H2, PostgreSQL, MariaDB, Lombok, Springdoc OpenAPI, Commons CSV, JJWT, JaCoCo), `application.yml` + `dev`/`test`/`postgres`/`mariadb` profiles.<br>**FE:** Vite + React + TS + MUI v6 theme, React Router v6, TanStack Query, Axios, React Hook Form + Zod, Vitest + RTL + MSW.<br>**Test:** Smoke context-load test & frontend Vitest harness test. |
| **PLAT-02** | **Liquibase Schema, Seed Data & Base Entities:** As a developer, all V1 tables, constraints, indexes, and reference seeds (`departments`, `task_categories`, bootstrap Admin) are managed via DB-agnostic Liquibase YAML with UUID PKs and common JPA base classes. | 5 | PLAT-01 | **BE:** Liquibase YAML changelogs (`001`–`008`), `BaseEntity` (`id`, `@Version`, `@CreatedDate`, `@LastModifiedDate`), `OwnedDiaryEntry`, `@EnableJpaAuditing`, `@EnableCaching` for `departments` & `task_categories`.<br>**Test:** `@DataJpaTest` verifying schema creation, unique constraints, indexes, seed rows, and `@Version` / audit timestamps on H2. |
| **PLAT-03** | **Global Error Handling, Pagination & OpenAPI:** As a developer, all REST endpoints share a unified `ApiException` + `@RestControllerAdvice` error envelope, `PageResponse<T>` pagination helper, and Swagger/OpenAPI 3.1 docs. | 3 | PLAT-01 | **BE:** `ApiException`, `GlobalExceptionHandler` (maps `ApiException`, `MethodArgumentNotValidException`, `OptimisticLockingFailureException` → `409`, `AccessDeniedException` → `403`, fallback `500`), `PageResponse<T>`, `Pageable` size cap (`≤100`), OpenAPI Bearer JWT config.<br>**Test:** `@WebMvcTest` verifying error JSON shape, human-readable messages, 409 lock mapping, and pagination cap. |
| **PLAT-04** | **Application Shell & Role-Aware Navigation:** As any user, I have a responsive MUI corporate light layout (240px desktop sidebar, mobile drawer, 56px top bar with role chip, Sign Out) and route guards enforcing auth & role rules. | 3 | PLAT-01 | **FE:** `AppLayout`, `AuthProvider`, Axios JWT interceptor + 401/403 auto-logout, `ProtectedRoute` & `RoleGuard` (`PENDING` locked to `/account`, `ADMIN`-only `/admin/users`), shared `MultiToggleGroup`, `StatusChip` (user-friendly labels), `ConfirmDialog`, `TablePagination` (default 20).<br>**Test:** RTL tests for route guards and responsive nav visibility per role. |

---

### Epic 1 — Authentication, Profile & Role Activation (17 pts)
*Branch:* `feature/rakhitha/auth-account`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-01** | **Sign Up:** Register with `name`, `email`, `password` (≥8 chars, ≥1 letter, ≥1 number); creates `PENDING` + `ACTIVE` user and returns JWT. | 3 | PLAT-02, PLAT-03 | **BE:** `POST /api/auth/signup`, BCrypt hashing, lowercase email uniqueness check (`409 EMAIL_ALREADY_EXISTS`), auto-login JWT with `iat_ms`.<br>**FE:** `/signup` form with Zod validation & confirm-password match; redirects to `/account`.<br>**Test:** Duplicate email, case-insensitive email, weak password, whitespace-only name, happy path. |
| **US-02** | **Sign In, Sign Out & DB-Backed JWT Validation:** Log in with email/password; every request validates JWT against DB `account_status == ACTIVE` and `iat_ms >= tokens_valid_after`; logout bumps `tokens_valid_after`. | 5 | US-01 | **BE:** `POST /api/auth/login`, `POST /api/auth/logout`, `JwtAuthenticationFilter` (checks signature, expiry, DB `ACTIVE` status, `tokens_valid_after` ms watermark).<br>**FE:** `/login` screen, token persistence, Sign Out button.<br>**Test:** Disabled account rejected immediately, post-logout token rejected (same-second ms precision), wrong password `401`, invalid/expired JWT. |
| **US-03** | **Pending-Role Gate:** `PENDING` users can access only `/account` and `/api/account/*`; all other routes redirect and APIs return `403`. | 2 | US-02, PLAT-04 | **BE:** `SecurityConfig` / `@PreAuthorize` blocking `PENDING` from all diary/dashboard/report/admin endpoints.<br>**FE:** Sidebar hides locked items; `/account` renders Pending Activation info banner; route guard redirects `/dashboard` → `/account`.<br>**Test:** `MockMvc` 403 checks across all non-account endpoints; RTL redirect test. |
| **US-04** | **Profile Management:** View read-only email, role, department, manager; update `name` and `start_date` with optimistic lock `version`. | 3 | US-02 | **BE:** `GET /api/account/me`, `PATCH /api/account/me` (checks client `version`).<br>**FE:** `/account` Profile card with save feedback & stale-version 409 banner.<br>**Test:** Valid update, blank name `400`, stale version `409`, read-only fields cannot be escalated via payload. |
| **US-05** | **Change Password & Revoke All Sessions:** Change password (verifying current password) and reset `tokens_valid_after` anytime via "Sign Out All Sessions". | 4 | US-02, US-04 | **BE:** `POST /api/account/change-password` (bumps `tokens_valid_after`, issues fresh JWT), `POST /api/account/revoke-sessions` (resets `tokens_valid_after = now()`).<br>**FE:** Security & Sessions card on `/account` with confirmation modal for Sign Out All Sessions.<br>**Test:** Wrong current password `400`, weak new password `400`, old tokens immediately invalidated after password change or revoke-sessions. |

---

### Epic 2 — Admin User & Department Assignment (16 pts)
*Branch:* `feature/rakhitha/admin-users`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-06** | **Manage Users — List, Search, Multi-Select Filter & Paginate:** Admin views all users, searches by name/email (`q`), filters by multi-select Role & Account Status pills and Department, paginated (default 20/page); plus scoped recruit lookup for Manager/Admin filters. | 4 | US-02, PLAT-03 | **BE:** `GET /api/admin/users` (`q`, `role[]`, `account_status[]`, `department_id`, `Pageable`), `GET /api/departments`, `GET /api/task-categories` (`@Cacheable`), `GET /api/recruits?q=&department_id=` (`MANAGER` & `ADMIN` scoped lookup).<br>**FE:** `/admin/users` (**Manage Users**) with left-aligned search box, Role & Status multi-select toggle pills, Department filter, 20/page pagination.<br>**Test:** Multi-value filters, case-insensitive name/email search, Manager `/api/recruits` scope (current + historical), non-Admin `403`, pagination bounds. |
| **US-07** | **Assign Role, Department & Manager (Atomic):** Admin assigns role, department, optional Manager (same-department active Manager, or least-reports auto-assign with first-query-result tie-breaker), first-manager auto-claim of `manager_id IS NULL` recruits/open items, optional `transfer_open_items` toggle, and Last-Admin guard. | 6 | US-06 | **BE:** `PATCH /api/admin/users/{id}` (single `@Transactional(rollbackFor = Exception.class)`), `ManagerAssignmentService` (least-reports query, auto-claim on first active Manager in dept, `transfer_open_items`, Last-Admin demotion guard `409`).<br>**FE:** Edit User modal with live auto-assign hint and `transfer_open_items` switch when reassigning a Recruit's manager.<br>**Test:** Cross-dept/disabled Manager rejected `400`, least-reports selection, first-Manager auto-claim, open-item transfer vs historical preservation, Last-Admin demotion blocked `409`, rollback on failure. |
| **US-08** | **Disable & Re-enable Accounts with Atomic Manager Handover:** Admin disables/re-enables accounts; disabling a Manager with active recruits or open records requires a same-department active replacement Manager and transfers them atomically while preserving closed history. | 6 | US-07 | **BE:** `GET /api/admin/users/{id}/handover-summary`, `POST /api/admin/users/{id}/disable` (single atomic transaction: validates replacement, transfers active recruits & non-closed Tasks/Issues/Feedback/Notes, preserves closed records, sets `DISABLED` + bumps `tokens_valid_after`), `POST /api/admin/users/{id}/enable` (triggers first-Manager auto-claim if applicable).<br>**FE:** Disable Manager Handover modal showing exact recruit/open-item counts and same-department replacement dropdown.<br>**Test:** Missing/invalid replacement `409`, atomic transfer verified across all 4 diary tables, closed records stay with disabled Manager, Last-Admin disable blocked `409`, immediate JWT invalidation, rollback test. |

---

### Epic 3 — Task Log (14 pts)
*Branch:* `feature/rakhitha/tasks`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-09** | **Create Task:** Recruit creates a task (`DRAFT` default, or `TODO`) with date, title, description, category, status, priority; `TODO` stamps department & manager immediately. | 3 | US-07 | **BE:** `POST /api/tasks`, `TaskService`, `AccessScopeResolver`, category validation.<br>**FE:** `+ New Task` right slide-over drawer on `/tasks` with Zod validation.<br>**Test:** Default `DRAFT` leaves manager/dept null; `TODO` stamps manager/dept; Manager/Admin create `403`; invalid category/priority `400`. |
| **US-10** | **Task Detail Page, Edit & State Machine:** Dedicated `/tasks/:id` page (reachable by clicking any task row); Recruit edits non-completed tasks and transitions `DRAFT → TODO → IN_PROGRESS → COMPLETED` with confirmation dialogs and `@Version` check. | 5 | US-09 | **BE:** `GET /api/tasks/{id}`, `PATCH /api/tasks/{id}` (strict state machine, stamps dept/manager on `DRAFT → TODO`, freezes `COMPLETED`, checks client `version`).<br>**FE:** `/tasks/:id` detail page with breadcrumb, stacked metadata, inline edit form, valid-only transition buttons, confirmation modals for Publish & Complete, read-only banner when `Completed` or Manager/Admin.<br>**Test:** Every valid transition, every illegal transition (`COMPLETED → *`, `TODO → DRAFT`, `DRAFT → COMPLETED`) returns `409` with human-readable message, stale version `409`. |
| **US-11** | **Delete Draft Task:** Recruit can delete own task only while `DRAFT` (with confirmation). | 2 | US-09 | **BE:** `DELETE /api/tasks/{id}` (`409` if non-`DRAFT`, `403`/`404` if not owner).<br>**FE:** Draft-only Delete button + confirmation modal on `/tasks/:id`.<br>**Test:** `DRAFT` delete succeeds; `TODO`/`IN_PROGRESS`/`COMPLETED` delete returns `409`; other Recruit delete rejected. |
| **US-12** | **Task Log Table — Multi-Select Filters, Searchable Recruit & Pagination:** Paginated `/tasks` table (20/page) with multi-select Status & Priority pills, Category & Date filters, searchable Recruit name/email autocomplete (Manager/Admin), compact truncated descriptions with full-text tooltips, strict role scoping. | 4 | US-10 | **BE:** `GET /api/tasks` (`JpaSpecificationExecutor` with `AccessScopeResolver`, multi-value `status[]`, `priority[]`, `category_id`, `date_from`, `date_to`, `recruit_id`, `Pageable`).<br>**FE:** `/tasks` table with left-aligned compact filter bar, full-text hover tooltips, clickable titles → `/tasks/:id`, 20/page pagination.<br>**Test:** Manager sees only assigned published tasks (never `DRAFT`), Admin sees all published, multi-select Status+Priority filtering, pagination & sort. |

---

### Epic 4 — Issue Log (14 pts)
*Branch:* `feature/rakhitha/issues`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-13** | **Create & Publish Issue:** Recruit logs an issue (`DRAFT` default or `OPEN`) with date, title, description, severity, status, optional resolution notes. | 3 | US-07 | **BE:** `POST /api/issues`, `IssueService`, stamping on `OPEN`.<br>**FE:** `+ New Issue` slide-over drawer on `/issues`.<br>**Test:** `DRAFT` vs `OPEN` stamping, required field validations, non-Recruit `403`. |
| **US-14** | **Resolve Issue (Mandatory `resolution_notes`):** Recruit moves `OPEN` or `IN_PROGRESS` issue to `RESOLVED` only when non-empty `resolution_notes` (≤4,000 chars) is provided; `RESOLVED` freezes read-only. | 4 | US-13 | **BE:** `PATCH /api/issues/{id}` enforcing `DRAFT → OPEN → IN_PROGRESS | RESOLVED` and non-blank `resolution_notes` on `RESOLVED` (`400` human-readable message).<br>**FE:** `/issues/:id` detail page with live Zod validation for `resolution_notes` when resolving, confirmation modal, read-only Resolved banner.<br>**Test:** Blank/whitespace `resolution_notes` rejected `400`, `OPEN → RESOLVED` & `IN_PROGRESS → RESOLVED` succeed, post-`RESOLVED` edits return `409`. |
| **US-15** | **Edit & Delete Draft Issue:** Recruit edits non-resolved issues with `@Version` check and deletes only while `DRAFT`. | 3 | US-13, US-14 | **BE:** `GET /api/issues/{id}`, `DELETE /api/issues/{id}` (Draft-only).<br>**FE:** Inline editing on `/issues/:id`, Draft-only Delete with confirmation.<br>**Test:** Stale `version` `409`, non-Draft delete `409`, ownership isolation. |
| **US-16** | **Issue Log Table — Multi-Select Filters, Searchable Recruit & Pagination:** Paginated `/issues` table (20/page) with multi-select Status & Severity pills, Date range, searchable Recruit autocomplete (Manager/Admin), compact truncated descriptions/resolution notes with full-text tooltips. | 4 | US-14 | **BE:** `GET /api/issues` (`status[]`, `severity[]`, `date_from`, `date_to`, `recruit_id`, `Pageable`).<br>**FE:** `/issues` table with left-aligned filter bar, full-text hover tooltips, clickable titles → `/issues/:id`, 20/page pagination.<br>**Test:** Role scoping (`DRAFT` excluded for Manager/Admin), multi-select Status+Severity, pagination. |

---

### Epic 5 — Feedback Notes (10 pts)
*Branch:* `feature/rakhitha/feedback`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-17** | **Draft, Submit & Close Feedback:** Recruit creates feedback (`DRAFT` default; `subject`, `type` [`Positive`/`Suggestion`/`Concern`], `details`), submits (`DRAFT → SUBMITTED`), and closes (`SUBMITTED → CLOSED`) via explicit buttons + confirmation modals. | 4 | US-07 | **BE:** `POST /api/feedback`, `PATCH /api/feedback/{id}`, `FeedbackService` state machine (`DRAFT → SUBMITTED → CLOSED`), stamping on Submit, freezing on `CLOSED`.<br>**FE:** `+ New Feedback` drawer + `/feedback/:id` detail page with one-way **Submit Feedback** & **Close Feedback** confirmation modals.<br>**Test:** Illegal transitions (`CLOSED → *`, `SUBMITTED → DRAFT`, `DRAFT → CLOSED`) return `409`, stamping verified. |
| **US-18** | **Edit & Delete Draft Feedback:** Recruit edits `DRAFT` or `SUBMITTED` feedback (`@Version` checked) and deletes only while `DRAFT`. | 3 | US-17 | **BE:** `GET /api/feedback/{id}`, `DELETE /api/feedback/{id}` (Draft-only).<br>**FE:** Inline edit form & Draft-only Delete on `/feedback/:id`.<br>**Test:** Edit allowed in `DRAFT`/`SUBMITTED`, blocked in `CLOSED` (`409`), delete blocked outside `DRAFT` (`409`), stale version `409`. |
| **US-19** | **Feedback Log Table — Multi-Select Filters, Searchable Recruit & Pagination:** Paginated `/feedback` table (20/page) with multi-select Type & Status pills, Date range, searchable Recruit autocomplete (Manager/Admin), compact truncated details with full-text tooltips, strict privacy scoping. | 3 | US-17 | **BE:** `GET /api/feedback` (`type[]`, `status[]`, `date_from`, `date_to`, `recruit_id`, `Pageable`).<br>**FE:** `/feedback` table with left-aligned filter bar, full-text hover tooltips, clickable subjects → `/feedback/:id`, 20/page pagination.<br>**Test:** Manager/Admin never see `DRAFT`, multi-select Type+Status, pagination. |

---

### Epic 6 — Additional Notes (10 pts)
*Branch:* `feature/rakhitha/notes`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-20** | **Create, Edit & Delete Private Notes with Tag Normalization:** Recruit creates notes (`PRIVATE` default; `title`, `content`, up to 20 lowercase deduplicated tags ≤30 chars), edits while `PRIVATE` or `SHARED_WITH_MANAGER`, and deletes only while `PRIVATE`. | 4 | US-07 | **BE:** `POST /api/notes`, `GET /api/notes/{id}`, `PATCH /api/notes/{id}`, `DELETE /api/notes/{id}`, `note_tags` normalization/deduplication & limits (`≤20` tags, `≤30` chars).<br>**FE:** `+ New Note` drawer + `/notes/:id` detail page with multi-tag chip editor and Private-only Delete.<br>**Test:** Tag lowercasing/trimming/dedup, 21st tag `400`, 31-char tag `400`, delete blocked after sharing `409`, stale version `409`. |
| **US-21** | **One-Way Share & Close Note:** Recruit shares `PRIVATE` note via **Share with Manager** (`PRIVATE → SHARED_WITH_MANAGER`, displayed as **Shared**) and closes via **Close Note** (`SHARED_WITH_MANAGER → CLOSED`) — explicit buttons with confirmation modals, never toggles. | 3 | US-20 | **BE:** State transitions in `NoteService`, stamping dept/manager on share, freezing on `CLOSED`.<br>**FE:** Explicit **Share with Manager** and **Close Note** buttons + confirmation modals on `/notes/:id`; user-friendly status chips (`Private`, `Shared`, `Closed`).<br>**Test:** Re-privatizing (`SHARED_WITH_MANAGER → PRIVATE`) rejected `409`, `PRIVATE → CLOSED` rejected `409`, post-`CLOSED` edit rejected `409`. |
| **US-22** | **Additional Notes Table — Multi-Select Status, Tag Filter, Searchable Recruit & Pagination:** Paginated `/notes` table (20/page) with multi-select Status pills (`Private` [Recruit], `Shared`, `Closed`), clickable tag chip filter, searchable Recruit autocomplete (Manager/Admin), compact truncated content with full-text tooltips. | 3 | US-21 | **BE:** `GET /api/notes` (`status[]`, `tag`, `date_from`, `date_to`, `recruit_id`, `Pageable`).<br>**FE:** `/notes` table with left-aligned filter bar, full-text hover tooltips, clickable titles → `/notes/:id`, clickable tag chips, 20/page pagination.<br>**Test:** Manager/Admin never see `PRIVATE` notes or their tags, tag filter case-insensitivity, pagination. |

---

### Epic 7 — Dashboard (9 pts)
*Branch:* `feature/rakhitha/dashboard`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-23** | **Recruit Dashboard:** Shows own summary counts (Tasks + completion % progress bar + private draft sub-count, Open Issues, Feedback, Notes), **Tasks by Priority** (`High`/`Medium`/`Low`), **Open Issues by Severity** (`Critical`/`High`/`Medium`/`Low`), and **Recent Entries** feed clicking straight into detail pages. | 4 | Epics 3–6 | **BE:** `GET /api/dashboard` (`DashboardService` aggregating role-scoped counts, completion %, priority/severity maps, and top recent entries).<br>**FE:** `/dashboard` Recruit view with KPI cards, progress bar, Priority & Severity breakdown cards, clickable Recent Entries table.<br>**Test:** Accurate completion % (drafts excluded from denominator), zero-task division guard (0%), priority & severity counts verified. |
| **US-24** | **Manager Dashboard:** Aggregate KPIs, Priority/Severity breakdowns, and Recent Entries across assigned recruits' published/shared records, with searchable Recruit name/email autocomplete filter. | 3 | US-23 | **BE:** Manager scope + optional `recruit_id` validation (`403` if recruit not assigned/overseen by Manager).<br>**FE:** Searchable Recruit autocomplete filter bar on `/dashboard` powered by `GET /api/recruits`.<br>**Test:** Unassigned recruit filter rejected `403`; drafts/private excluded from all counts and feed. |
| **US-25** | **Admin Dashboard:** Organization-wide KPIs, Priority/Severity breakdowns, Recent Entries (filterable by Department & searchable Recruit autocomplete), plus **Pending Accounts** KPI count card & alert banner linking to Manage Users filtered to `Pending`. | 2 | US-23, US-06 | **BE:** Admin scope + `department_id`/`recruit_id` filters + `pendingUsersCount` in dashboard DTO.<br>**FE:** Dedicated **Pending Accounts** KPI card + alert banner linking to `/admin/users?role=PENDING`.<br>**Test:** `pendingUsersCount` accuracy, department + recruit filtering, drafts/private excluded. |

---

### Epic 8 — Reports (CSV Export) (11 pts)
*Branch:* `feature/rakhitha/reports-csv`

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-26** | **Dedicated `/reports` CSV Generation & Inline Table CSV Exports:** Download CSV by date range (`date_from <= date_to`), report type (`TASKS`, `ISSUES`, `FEEDBACK`, `COMBINED`), optional `include_shared_notes`, searchable Recruit scope; plus inline **Export CSV** buttons on Tasks, Issues, Feedback, Notes tables. | 5 | Epics 3–6 | **BE:** `ReportController` (presentation layer calling existing Domain Services for full filtered DTOs — zero repository dependency), `GET /api/reports/export` + inline export endpoints.<br>**FE:** `/reports` screen with searchable Recruit autocomplete, date-range validation, switches, and inline Export CSV triggers on all 4 log pages.<br>**Test:** `date_from > date_to` returns `400`, inline export exports all filtered rows across all pages (not just current UI page), Manager cannot export unassigned recruit (`403`). |
| **US-27** | **Report Privacy & Scoping Enforcement:** Strictly enforces role scope; `DRAFT`/`PRIVATE` never appear in Manager/Admin CSVs; Recruit reports exclude drafts by default with optional `include_own_drafts` toggle. | 3 | US-26 | **BE:** Reuse `AccessScopeResolver` inside Domain Services; ignore/reject `include_own_drafts=true` for Manager/Admin.<br>**FE:** Hide `Include Own Drafts` switch for Manager/Admin.<br>**Test:** Security integration tests attempting to exfiltrate `DRAFT`/`PRIVATE` rows or another user's records via `/api/reports/export`. |
| **US-28** | **Clean CSV Format, Formula Neutralization & UI Column Parity:** UTF-8 CSV with RFC 4180 escaping, formula-injection neutralization (`=`, `+`, `-`, `@`, `\t`, `\r`), `entry_type` column on `COMBINED`, and exact column parity with UI tables on inline exports. | 3 | US-26 | **BE:** Stateless `CsvReportWriter` (Apache Commons CSV) with formula-prefix sanitization and explicit header mappings matching `doc/UX.md`.<br>**Test:** Unit tests for formula injection payloads (`=SUM(A1)`, `+cmd`, `-1+1`, `@SUM`), commas/newlines/quotes, UTF-8 characters, and exact header parity with UI tables. |

---

### Epic 9 — End-to-End Integration, Verification & Release Readiness (6 pts)
*Branch:* `feature/rakhitha/qa-hardening`

| ID | User Story | Pts | Dependencies | Key Tasks |
|---|---|---:|---|---|
| **QA-01** | **Full End-to-End Journey & Cross-Profile Verification:** Verify all 4 role journeys (`PENDING`, `RECRUIT`, `MANAGER`, `ADMIN`), JaCoCo backend coverage & Vitest frontend coverage across all `US-01`–`US-28`, and verify Liquibase changelog portability. | 4 | Epics 0–8 | Run full `./mvnw verify` (JUnit 5 + MockMvc + `@SpringBootTest` + JaCoCo) and `npm test` + `npm run build`; run live UI E2E verification across all roles (signup → pending → admin activation → recruit CRUD/transitions → detail pages → pagination → multi-select pills → CSV download → manager handover disable → session revocation). |
| **QA-02** | **Developer README & Local Runbook:** Document zero-dependency local startup (file-based H2 `dev` profile, Vite dev server, OpenAPI Swagger URL, default bootstrap Admin credentials, and PostgreSQL/MariaDB profile switching). | 2 | QA-01 | Update root `README.md` with setup, test, and profile configuration instructions. |

---

## 4. Risk Register & Mitigations

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| **Manager handover partial failure** (recruits moved, open items left behind) | Low | High | Single `@Transactional(rollbackFor = Exception.class)` service method in `AdminUserService`; dedicated rollback integration test. |
| **Same-second JWT revocation race** (`iat` rounded to whole seconds) | Medium | High | Store `iat_ms` (epoch millis) in JWT claims and compare against millisecond-precision `users.tokens_valid_after`. |
| **Liquibase / JPQL dialect drift** (works on H2, breaks on PostgreSQL/MariaDB) | Medium | Medium | Strictly Liquibase YAML (zero SQL), canonical `VARCHAR(36)` UUIDs, zero `nativeQuery = true`, `lower(...)` for case-insensitive search. |
| **Stale-tab overwrites** (Recruit edits task in two tabs or Admin edits concurrently) | Medium | Medium | Client sends loaded `version` on every `PATCH`; JPA `@Version` + explicit version check return `409 OPTIMISTIC_LOCK_CONFLICT` with reload prompt. |
| **CSV formula injection** from user-entered titles/notes | Low | High | Neutralize leading `=`, `+`, `-`, `@`, `\t`, `\r` in `CsvReportWriter` + dedicated unit test suite. |
| **Pagination vs. CSV export mismatch** (exporting only 20 visible rows) | Low | Medium | List UI calls `findAll(spec, pageable)`; Export controller calls `findAll(spec, sort)` (unpaged) through the same Domain Service & `AccessScopeResolver`. |

---

## 5. Execution & PR Cadence

Each Milestone/Epic will be delivered on its own branch (`feature/rakhitha/<epic>`) and PR'd into `rakhitha/main` for clean, reviewable increments:

1. `feature/rakhitha/foundation` (Epic 0) → PR → `rakhitha/main`
2. `feature/rakhitha/auth-account` (Epic 1) → PR → `rakhitha/main`
3. `feature/rakhitha/admin-users` (Epic 2) → PR → `rakhitha/main`
4. `feature/rakhitha/tasks` (Epic 3) & `feature/rakhitha/issues` (Epic 4) → PR → `rakhitha/main`
5. `feature/rakhitha/feedback` (Epic 5) & `feature/rakhitha/notes` (Epic 6) → PR → `rakhitha/main`
6. `feature/rakhitha/dashboard-reports` (Epic 7, Epic 8, Epic 9) → PR → `rakhitha/main`

---

# Part B — V2 Project Plan (Approved Scope)

**Status:** Approved scope; ready for development  
**Baselines:** [`doc/REQUIREMENTS.md`](./REQUIREMENTS.md) Sections 11.1–11.21 · [`doc/ARCHITECTURE.md`](./ARCHITECTURE.md) Sections 15–22 · [`doc/UX.md`](./UX.md) · [`doc/ux-v2-prototype.html`](./ux-v2-prototype.html)  
**Branching:** `feature/rakhitha/<epic-slug>` → PR into `rakhitha/main`; one Liquibase changeset per PR, numbered in merge order.


## 6. V2 Summary & Milestones

V2 is **8 Epics** (**44 stories**, **131 points**) in the seven phases of ARCHITECTURE Section 21.5. Each milestone leaves `rakhitha/main` releasable.


| Milestone | Epics | Stories | Points | Exit Criteria |
|---|---|---:|---:|---|
| **M6 — V2 Platform & Two-Factor** | Epic 10, Epic 11 | 16 | 43 | Mail gateway, notifications, SMTP monitor; domain rule and full TOTP flows |
| **M7 — Account Recovery & User Detail** | Epic 12 | 12 | 29 | Verification, password reset, temporary passwords, User Account Detail |
| **M8 — Reference Data & Task Model** | Epic 13, Epic 14 | 4 | 16 | Admin departments/categories; creator/assignee refactor passes full regression |
| **M9 — Work Management** | Epic 15 | 7 | 31 | Links (both sides), Blocked, Manager tasks, due dates/time, comments, history, board |
| **M10 — Dashboard V2 & Release** | Epic 16, Epic 17 | 5 | 12 | System row and counters; V2 E2E and database matrix green; docs updated |
| **Total (V2)** | **8 Epics** | **44** | **131** | **V2 on `rakhitha/main`** |

```mermaid
flowchart LR
    M6["M6: Platform & 2FA\n(Epic 10, 11)"] --> M7["M7: Account Recovery\n(Epic 12)"]
    M8["M8: Reference Data & Task Model\n(Epic 13, 14)"] --> M9["M9: Work Management\n(Epic 15)"]
    M7 --> M10["M10: Dashboard V2 & Release\n(Epic 16, 17)"]
    M9 --> M10
```

**Not in V2 (V3, approved in REQUIREMENTS Section 12; planned in Part C):** onboarding checklists, global search / tags, dashboard analytics charts, and additional reports with the Recruit Progress Summary PDF. Department transfers, per-record manager transfer, and Manager department moves are not in scope (REQUIREMENTS Section 9); the self-signup toggle / Admin user creation (A.1) and task hierarchies (C.11) are dropped.

M8 has no dependency on M6/M7 and can run in parallel. Epic 14 lands alone (intentional compile break, Section 20.1) before any Epic 15 story starts.

## 7. V2 Definition of Done (in addition to Section 2)

1. **Clock & time zone:** no direct `Instant.now()` / `LocalDate.now()` in services; tests use a fixed `Clock`.
2. **Mail:** every send goes through `MailGateway`; failures create an Admin notification; GreenMail covers success and failure.
3. **Secrets:** no secret, hash, token or recovery code in logs, notifications, audit rows or DTOs; sensitive responses send `Cache-Control: no-store`.
4. **Liquibase:** new changeset per PR, portable types, verified on H2, PostgreSQL and MariaDB.
5. **Scope & privacy:** task scope uses `assignee`; draft/private rules apply to links, comments, history and time entries.
6. **Messages:** dead-end states end with "Contact an administrator for help." and never show Admin emails.
7. **UX parity:** screens match `doc/ux-v2-prototype.html`.

## 8. V2 Epic & User Story Breakdown

Story IDs `US-xx` match `doc/REQUIREMENTS.md`; `V2PLAT`, `DASH2` and `V2QA` are delivery stories without a requirements ID.


### Epic 10 — V2 Platform: Clock, Mail Gateway, Purge Job & Admin Notifications (17 pts)
*Branch:* `feature/rakhitha/v2-platform` · *Phase:* 1 · *Architecture:* Sections 16, 21 (ADR-23–27)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **V2PLAT-01** | **Clock & Business Time Zone:** As a developer, all time rules read an injected `Clock` and `APP_BUSINESS_TIME_ZONE` (default `UTC`). | 2 | — | **BE:** `Clock` bean, `app.business-time-zone`; refactor V1 `Instant.now()` call sites. **Test:** fixed-clock tests. |
| **V2PLAT-02** | **SMTP Configuration & Mail Gateway:** As an operator, I configure SMTP (host, port, user, password, from, sender name, `NONE`/`SSL`/`STARTTLS`, 30 s timeout); all mail goes through one gateway. | 5 | V2PLAT-01 | **BE:** `MailProperties` validation, `MailGateway.sendNow` (3-permit bulkhead, 2 s wait) and `sendAfterCommit` (`mailExecutor`), templates. **Test:** GreenMail, bulkhead saturation. |
| **V2PLAT-03** | **Expired Data Purge Job:** As an operator, expired verification accounts, challenges, reset tokens and TOTP setups are removed by one cleanup job every `app.cleanup.interval` (default `PT15M`). | 2 | V2PLAT-01 | **BE:** `ExpiredDataPurgeJob`, one transaction per step, INFO summary. **Test:** fixed-clock purge cases. |
| **US-48** | **Admin Notifications:** As an Admin, I review, acknowledge and delete system notifications; nav badge shows the unacknowledged count. | 5 | V2PLAT-02 | **BE:** `009-create-admin-notifications`, `AdminNotificationService.record` (`REQUIRES_NEW`), list/ack/ack-all/delete. **FE:** `/admin/notifications`, nav badge. |
| **US-47** | **SMTP Connectivity Monitoring:** As an Admin, I am warned when the mail server is unreachable. | 3 | US-48 | **BE:** `SmtpHealthMonitor` (startup + `PT15M`), notification on transition to failed. **FE:** warning banner data for the System row. |

### Epic 11 — Allowed Signup Domains & TOTP Two-Factor (26 pts)
*Branch:* `feature/rakhitha/v2-totp` · *Phase:* 2 · *Architecture:* Section 15 (ADR-11–16)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-29** | **Allowed Signup Email Domains:** exact, case-insensitive domain list checked at signup only. | 2 | — | **BE:** `SecurityPolicyProperties`, signup check before duplicate check. **FE:** signup field error. |
| **US-30** | **Per-Role TOTP Policy Configuration:** `NOT_AVAILABLE`/`OPTIONAL`/`MANDATORY` per role; issuer `Onboarding-Diary`. | 2 | — | **BE:** properties, `TotpPolicyResolver` (incl. `PENDING` rule). |
| **US-31** | **Optional Self-Enrollment:** enroll from Account with QR code, confirm code, 10 recovery codes. | 5 | US-30 | **BE:** `010-create-two-factor`, `SecretCipher`, `TwoFactorService` enrollment, `no-store` headers. **FE:** `TwoFactorCard`, 3-step `EnrollTotpDialog` (`qrcode.react`, .txt download). |
| **US-32** | **Mandatory Enrollment:** forced enrollment at signup/login when policy is mandatory. | 3 | US-31, US-33 | **BE:** `ENROLLMENT_REQUIRED` challenge. **FE:** `/login/enroll`. |
| **US-33** | **Login with TOTP or Recovery Code:** second sign-in step with replay protection and 5-attempt limit. | 5 | US-31 | **BE:** `mfa_challenges`, `MfaChallengeService`, conditional updates. **FE:** `TotpVerifyStep`, `VerificationCodeField`. |
| **US-34** | **Change Device** | 2 | US-31 | **BE/FE:** pending secret swap, `ChangeDeviceDialog`. |
| **US-35** | **Manage Recovery Codes:** count and regenerate. | 2 | US-31 | **BE/FE:** `RecoveryCodeService`, `RecoveryCodesDialog`. |
| **US-36** | **Unenroll When Optional** | 1 | US-31 | **BE:** `409 TOTP_UNENROLL_NOT_ALLOWED` under mandatory. |
| **US-37** | **TOTP on Change Password** | 1 | US-33 | **BE:** step-up in `AccountService.changePassword`; 5 failures revoke sessions. |
| **US-38** | **Admin Reset of Another User's TOTP:** with Admin re-authentication. | 2 | US-33 | **BE:** `POST /api/admin/users/{id}/totp/reset`. **FE:** `ResetTwoFactorDialog`. |
| **US-39** | **Operations Emergency Reset:** `APP_SECURITY_TOTP_RESET_EMAIL` at startup. | 1 | US-31 | **BE:** `TotpResetRunner`. |

### Epic 12 — Email Verification, Password Reset & User Account Detail (29 pts)
*Branch:* `feature/rakhitha/v2-account-recovery` · *Phase:* 3 · *Architecture:* Sections 16, 17, 22 (ADR-17–22, 28–31)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-40** | **Email Verification Configuration:** disabled by default; requires SMTP and `app.public-base-url`. | 1 | V2PLAT-02 | **BE:** startup validation. |
| **US-41** | **Signup into Email Verification:** new accounts start as `EMAIL_VERIFICATION`; send failure rolls back with `503 EMAIL_DELIVERY_FAILED`. | 3 | US-40, US-48 | **BE:** `011-create-email-verification`, `sendNow` in signup transaction. |
| **US-42** | **Verify Email:** signed-in user opens link and re-enters password (5 wrong → link invalid). | 3 | US-41 | **BE:** `POST /api/account/verify-email`. **FE:** `/verify-email`. |
| **US-43** | **Resend Verification Email:** 1/min, 5/day; deadline not extended. | 2 | US-41 | **BE/FE:** resend endpoint, Account banner action. |
| **US-44** | **Unverified Account Expiry:** hard-delete after 24 h. | 1 | US-41, V2PLAT-03 | **BE:** purge step. |
| **US-45** | **Admin Handling of Unverified Accounts:** filter, count, resend, delete; no role assignment. | 2 | US-41 | **BE:** `DELETE /api/admin/users/{id}` (unverified only). |
| **US-46** | **Delivery Failure Handling:** human-readable error and Admin notification. | 1 | US-41, US-48 | **Test:** GreenMail stopped. |
| **US-49** | **Request Password Reset:** generic response, limits, after-commit send. | 3 | V2PLAT-02 | **BE:** `012-create-password-reset`, `PasswordResetService`. **FE:** `/forgot-password`. |
| **US-50** | **Reset Password via Link:** 30-min single-use link, TOTP if enrolled, sessions revoked, confirmation email. | 3 | US-49, US-33 | **FE:** `/reset-password`. |
| **US-51** | **Admin Sets Temporary Password:** 24 h expiry, Admin re-authentication. | 2 | US-38 | **BE:** `setTemporaryPassword`. **FE:** Set password dialog. |
| **US-52** | **Forced Password Change at Login:** `PASSWORD_CHANGE` challenge before any session. | 3 | US-51, US-33 | **FE:** Set New Password login step. |
| **US-65** | **User Account Detail:** list-only Manage Users; `/admin/users/:id` holds all user actions. | 5 | US-38, US-45, US-51 | **BE:** `013-user-account-detail`, `AdminUserQueryService`, `GET /api/admin/users/{id}`. **FE:** `UserAccountDetailPage`, dialogs moved from list. |

### Epic 13 — Admin-Managed Departments & Task Categories (8 pts)
*Branch:* `feature/rakhitha/v2-reference-data` · *Phase:* 4 · *Architecture:* Section 19

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-54** | **Manage Departments:** create, rename, deactivate/reactivate, delete only when unused. | 3 | — | **BE:** `014-reference-data-admin`, `409 REFERENCE_DATA_IN_USE`, cache eviction. **FE:** `/admin/departments`. |
| **US-55** | **Manage Task Categories:** global or department scope. | 3 | US-54 | **FE:** `/admin/task-categories`. |
| **US-56** | **Category Choices for Tasks:** only active categories of active departments offered. | 2 | US-55 | **BE:** `TaskService` validation. **FE:** filtered category select, Inactive label. |

### Epic 14 — Task Creator / Assignee Refactor (8 pts)
*Branch:* `feature/rakhitha/v2-task-assignee` · *Phase:* 5 · *Architecture:* Section 20.1

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-57** | **Creator & Assignee:** rename `owner` → `creator`, add `assignee`; every task view, filter, dashboard, report and CSV scopes by assignee. | 8 | — | **BE:** `015-task-creator-assignee`, `ScopedDiaryEntry`, `TaskPermissionPolicy`. **FE:** types and filters. **Test:** full regression on H2/PostgreSQL/MariaDB; no `owner` left in task code. |

### Epic 15 — Work Management & Collaboration (31 pts)
*Branch:* `feature/rakhitha/v2-work-management` · *Phase:* 6 · *Architecture:* Sections 20, 21.3, 22 (ADR-28/29)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-59** | **Link & Block (both sides):** link from Task Details or Issue Details; open issue blocks task; resolving all unblocks to In Progress. | 8 | US-57 | **BE:** `016-task-issue-links`, `TaskIssueLinkService`, `TaskBlockingService`, issue-then-task lock order, `LINK_TARGET_CLOSED`. **FE:** `LinkRecordDialog`, `LinkedRecordsList`. |
| **US-58** | **Manager-Assigned Task:** Manager creates `TODO` task for own recruit. | 3 | US-57, US-56 | **BE:** `assignee_id` on create, permissions. **FE:** Manager New Task form. |
| **US-63** | **Due Dates & Time:** due date, estimate, time entries, overdue (red date; board badge), CSV columns. | 5 | US-57 | **BE:** `019-time-entries`, overdue query. **FE:** `TimeEntriesPanel`. |
| **US-60** | **Comments:** flat, 2,000 chars, 15-min edit window. | 3 | US-57 | **BE:** `017-comments`. **FE:** `CommentsPanel`. |
| **US-61** | **Manager Close:** Acknowledge & close Feedback and Shared Notes. | 2 | US-60 | **BE:** acknowledge endpoints. **FE:** dialog. |
| **US-62** | **History:** append-only field history; draft-time rows only for creator. | 5 | US-57 | **BE:** `018-audit-events`, `AuditRecorder`, `DiaryChildCleaner`. **FE:** `HistoryTab`. |
| **US-64** | **Kanban Board:** drag by state machine; Blocked drop opens link dialog; Manager/Admin read-only. | 5 | US-59, US-63 | **BE:** `GET /api/tasks/board`. **FE:** `@dnd-kit/core` board, List/Board toggle. |

### Epic 16 — Dashboard V2 (5 pts)
*Branch:* `feature/rakhitha/v2-dashboard` · *Phase:* 7 · *Architecture:* Sections 11.17–11.18, 18

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **DASH2-01** | **Admin System Row:** SMTP warning, Pending Accounts, Awaiting Email Verification and Unacknowledged Notifications above the filters; Manager row hidden. | 3 | US-47, US-48, US-41 | **BE:** system counters endpoint. **FE:** System row. |
| **DASH2-02** | **Work Management Counters:** Blocked and Overdue cards honour filters. | 2 | US-59, US-63 | **BE/FE:** dashboard summary fields. |
| **US-53** | **Dashboard Pie Charts** — *already delivered in PR #157 (`BreakdownPieChart`); keep current styling.* | 0 | — | Regression only. |

### Epic 17 — V2 Integration, Verification & Release (7 pts)
*Branch:* `feature/rakhitha/v2-release` · *Phase:* 7 · *Architecture:* Section 12.2, 15.10, 16.7, 17.6, 20.5, 22.7

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **V2QA-01** | **Cross-Feature E2E & Security Regression:** signup → verify → enroll → reset → Admin detail; task links and board; database matrix. | 5 | All V2 epics | **Test:** GreenMail E2E, H2/PostgreSQL/MariaDB Liquibase run, secret-free logs, `no-store` headers. |
| **V2QA-02** | **V2 Docs & Release Notes:** configuration reference, operations runbook (SMTP, TOTP reset), updated prototype. | 2 | V2QA-01 | **Docs:** README, `doc/` updates. |

## 9. V2 Risk Register

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| **Slow SMTP exhausts DB connections** (send inside signup transaction) | Medium | High | Mail bulkhead (3 permits, 2 s wait) and fast fail when SMTP is known down (ADR-23); load test in V2QA-01. |
| **Creator/assignee rename misses a call site** | Medium | High | No `owner` alias on tasks, so compile and type errors find call sites; Epic 14 lands alone with full regression. |
| **Deadlocks on link / resolve / publish** | Low | High | Single lock order: issue, then tasks by `id` (ADR-29); concurrency test in US-59. |
| **Account takeover via recovery paths** | Low | High | Re-authentication, single-use expiring tokens, session revocation on every path (Section 21.4). |
| **Liquibase drift across H2 / PostgreSQL / MariaDB** | Medium | Medium | Explicit `columnDataType` on renames; database matrix in every migration PR. |
| **Lockout of the only Admin** (lost device and codes) | Low | High | `APP_SECURITY_TOTP_RESET_EMAIL` runbook (US-39, V2QA-02). |
| **Accepted gaps** — no in-app login rate limit; Admin security actions only in `INFO` logs | — | Medium | Accepted for V2 (ARCHITECTURE 21.4); login rate limiting at an edge proxy / WAF (e.g. Cloudflare) on `/api/auth/**`. |

## 10. V2 Execution & PR Cadence

1. `feature/rakhitha/v2-platform` (Epic 10) → `feature/rakhitha/v2-totp` (Epic 11)
2. `feature/rakhitha/v2-account-recovery` (Epic 12)
3. In parallel with 1–2: `feature/rakhitha/v2-reference-data` (Epic 13) → `feature/rakhitha/v2-task-assignee` (Epic 14, alone)
4. `feature/rakhitha/v2-work-management` (Epic 15; may split into links, Manager tasks, time, comments/history, board PRs)
5. `feature/rakhitha/v2-dashboard` (Epic 16) → `feature/rakhitha/v2-release` (Epic 17)

---

# Part C — V3 Project Plan (Approved Scope)

**Status:** Approved scope; development starts only when triggered from the main session  
**Baselines:** [`doc/REQUIREMENTS.md`](./REQUIREMENTS.md) Section 12 · [`doc/ARCHITECTURE.md`](./ARCHITECTURE.md) Section 23 (ADR-32–39) · [`doc/UX.md`](./UX.md) Section 6 · [`doc/ux-v3-prototype.html`](./ux-v3-prototype.html)  
**Branching:** `feature/rakhitha/<epic-slug>` → PR into `rakhitha/main`; Liquibase changesets `020`+ numbered in merge order.

## 11. V3 Summary & Milestones

V3 is **7 Epics** (**24 stories**, **88 points**) in the six phases of ARCHITECTURE Section 23.10. Each milestone leaves `rakhitha/main` releasable.

| Milestone | Epics | Stories | Points | Exit Criteria |
|---|---|---:|---:|---|
| **M11 — Data Foundations & Tags** | Epic 18, Epic 19 | 4 | 13 | Event timestamps and `recruit_since` backfilled on all three databases; tags and Any/All filters on Tasks, Board, Issues, Notes |
| **M12 — Search & Tag Cloud** | Epic 20 | 2 | 8 | Dashboard search bar, Search results page, Tags card |
| **M13 — Onboarding Checklists** | Epic 21 | 5 | 24 | Checklist CRUD, Duplicate, AUTO and MANUAL generation, progress cards, Checklist filter |
| **M14 — Analytics & Management Reports** | Epic 22, Epic 23 | 9 | 31 | Four dashboard charts + All categories page; four reports with preview/CSV; Progress Summary page with print-to-PDF |
| **M15 — V3 Release** | Epic 24 | 4 | 12 | V3 E2E and database matrix green; new README with document guide, role-based User Guide, release notes |
| **Total (V3)** | **7 Epics** | **24** | **88** | **V3 on `rakhitha/main`** |

```mermaid
flowchart LR
    M11["M11: Data & Tags\n(Epic 18, 19)"] --> M12["M12: Search & Tag Cloud\n(Epic 20)"]
    M11 --> M14["M14: Analytics & Reports\n(Epic 22, 23)"]
    M13["M13: Checklists\n(Epic 21)"] --> M14
    M12 --> M15["M15: V3 Release\n(Epic 24)"]
    M14 --> M15
```

M13 has no dependency on M11/M12 and can run in parallel. Epic 23 needs Epic 18 (timestamps, cohorts) and Epic 21 (checklist progress).

## 12. V3 Definition of Done (in addition to Sections 2 and 7)

1. **Scope:** search, tag cloud, charts and reports use only `AccessScopeResolver` Specifications; role × draft/private matrix tests match the list pages.
2. **Portability:** no dialect-specific SQL (no full-text, `date_trunc`, `DATE_FORMAT`); `LIKE` wildcards escaped; changesets verified on H2, PostgreSQL and MariaDB.
3. **Same numbers everywhere:** dashboard cards, report pages and CSVs read `ProgressAggregator`; overdue buckets sum to the Overdue counter.
4. **Transactions:** checklist generation is all-or-nothing in the caller's transaction; lock order `users` → checklists by `id` (ADR-33).
5. **Accessibility:** every chart has View as table; tag cloud sizes are not the only signal (tooltip shows the count).
6. **UX parity:** screens match `doc/ux-v3-prototype.html`; print output shows only report content.

## 13. V3 Epic & User Story Breakdown

Story IDs `US-xx` match `doc/REQUIREMENTS.md`; `V3DATA`, `V3CL`, `V3RPT` and `V3QA` are delivery stories without a requirements ID.

### Epic 18 — Event Timestamps & Recruit Since (5 pts)
*Branch:* `feature/rakhitha/v3-data` · *Phase:* 8 · *Architecture:* Section 23.2 (ADR-37, ADR-39)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **V3DATA-01** | **Event Timestamps:** As a developer, tasks record `completed_at` and issues `published_at` / `resolved_at`, backfilled from history. | 3 | — | **BE:** `023-event-timestamps` with audit-based backfill; status machines set/clear values. **Test:** backfill on H2/PostgreSQL/MariaDB; pre-history records stay `NULL`. |
| **V3DATA-02** | **Recruit Since:** As a Manager, cohorts use the date a user first became a Recruit. | 2 | — | **BE:** `024-recruit-since` (backfill `start_date`, else signup date); set once in `AdminUserService`. **Test:** not changed by profile edits or later role changes. |

### Epic 19 — Tags on Tasks & Issues (8 pts)
*Branch:* `feature/rakhitha/v3-tags` · *Phase:* 9 · *Architecture:* Sections 23.2, 23.5 (ADR-34)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-71** | **Tags on Tasks & Issues:** As a Recruit (or the creator of a Manager/checklist task), I tag tasks and issues with suggestions. | 5 | — | **BE:** `022-task-issue-tags`, shared `TagNormalizer`, replace-set save, audit row, `GET /api/tags/suggest`; Tags in Task/Issue CSV. **FE:** `TagEditor` on Task/Issue detail and create; Tags column. **Test:** normalization, creator-only edit on Manager tasks. |
| **US-72** | **Multi-Tag Filter:** As any user, I filter Tasks, Board, Issues and Notes by several tags with Any or All. | 3 | US-71 | **BE:** `tags=&tag_match=` Specifications (EXISTS / COUNT DISTINCT); Notes `tag=` alias. **FE:** `TagFilter` + Any/All pills. **Test:** Any/All on all four lists and the board. |

### Epic 20 — Global Search & Tag Cloud (8 pts)
*Branch:* `feature/rakhitha/v3-search` · *Phase:* 10 · *Architecture:* Section 23.5 (ADR-35)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-73** | **Global Search:** As any user, I search tasks, issues, feedback and notes from the dashboard and see grouped results. | 5 | US-71 | **BE:** `SearchService` (`LOWER … LIKE … ESCAPE`, all words, min 2 chars), `GET /api/search` with type counts. **FE:** dashboard search bar, `/search` page with search bar, Type pills, Recruit/Department filters, paging. **Test:** role × type × draft/private matrix; wildcard escaping; CLOB fields on three databases. |
| **US-74** | **Tag Cloud:** As any user, I see the top 30 tags on my dashboard and click one to search by it. | 3 | US-71, US-73 | **BE:** `GET /api/dashboard/tags` (three scoped `GROUP BY` merged). **FE:** `TagCloudCard` (five sizes, tooltip count) → `/search?tags=`. **Test:** follows dashboard filters and privacy. |

### Epic 21 — Onboarding Checklists (24 pts)
*Branch:* `feature/rakhitha/v3-checklists` · *Phase:* 11 · *Architecture:* Sections 23.2–23.4 (ADR-32, ADR-33)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-67** | **Manage Checklists:** As a Manager (own department) or Admin, I maintain checklists of task templates. | 8 | — | **BE:** `020-checklists`, `ChecklistService`, `ChecklistPermissionPolicy`, enable validation, delete only without runs; block deactivating categories used by enabled checklists. **FE:** `/checklists` list, detail/editor with rows. **Test:** department permissions, case-insensitive unique name, edits affect future runs only. |
| **V3CL-01** | **Duplicate Checklist:** As an Admin, I duplicate a checklist to another department from its detail page, optionally creating missing categories. | 3 | US-67 | **BE:** `POST /api/checklists/{id}/duplicate` with category mapping and `create_missing_categories`, one transaction. **FE:** Duplicate dialog with Categories table + checkbox. **Test:** Global kept, same-name match, created, cleared; code clash rolls back. |
| **US-68** | **Automatic Generation:** As an Admin, assigning a recruit their first department and Manager runs that department's enabled AUTO checklists. | 5 | US-67 | **BE:** `021-checklist-runs`, `ChecklistGenerationService`, hook in `AdminUserService`; unique run constraint. **FE:** AUTO banner on User Account Detail. **Test:** trigger matrix, assignment rollback on `CHECKLIST_INVALID`, creator = Manager, due dates in business zone. |
| **US-69** | **Manual Generation:** As a Manager or Admin, I generate an enabled MANUAL checklist for a recruit from its detail page. | 3 | US-68 | **BE:** `POST /api/checklists/{id}/runs`, lock order, `409 CHECKLIST_ALREADY_RUN`. **FE:** Generate dialog (already-run recruits disabled). **Test:** concurrent runs → one `409`; concurrent Admin assignment + run, no deadlock. |
| **US-70** | **Checklist Progress:** As a Recruit, Manager or Admin, I track progress per checklist and filter tasks by checklist. | 5 | US-68 | **BE:** `ChecklistProgressService`, `GET /api/recruits/{id}/checklist-progress`, `checklist_id` filter, Checklist column in Task CSV. **FE:** dashboard progress cards, Runs tab, Checklist filter on Tasks/Board, *From checklist* on Task detail. **Test:** counts, estimated/logged hours, overdue, deleted task drops out. |

### Epic 22 — Dashboard Analytics Charts (12 pts)
*Branch:* `feature/rakhitha/v3-analytics` · *Phase:* 12 · *Architecture:* Section 23.6 (ADR-37)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-75** | **Trend Charts:** As any user, I see task completion velocity and issue opened/resolved trends by Day, Week or Month, with a date-range filter placed directly above them. | 5 | V3DATA-01 | **BE:** `PeriodBucketer`, `GET /api/dashboard/trends` (`range=LAST_12_MONTHS|ALL_TIME` or `date_from`/`date_to`), `400 TREND_RANGE_TOO_LARGE`. **FE:** time-series date filter bar (default rolling Last 12 months, All time, custom From/To) directly above the two trend cards (all counters/pie charts/tags/categories/overdue stay above it); Day/Week/Month selector, partial-period marker. **Test:** DST, ISO week over year end, empty buckets, limits. |
| **US-76** | **Category Distribution:** As any user, I see tasks by category (top 10 + Other) and open the full breakdown. | 3 | — | **BE:** `GET /api/dashboard/categories?limit=`. **FE:** bar card + `/dashboard/categories` page carrying dashboard filters. **Test:** Other fold, status counts. |
| **US-77** | **Overdue by Days:** As any user, I see overdue tasks bucketed by days overdue. | 2 | — | **BE:** `GET /api/dashboard/overdue-buckets`. **FE:** bar card. **Test:** bucket sum equals the Overdue counter; boundary days. |
| **US-78** | **Chart Accessibility:** As any user, I can view every chart as a table. | 2 | US-75–77 | **FE:** View as table toggle on each card. **Test:** table values equal chart data; keyboard access. |

### Epic 23 — Management Reports & Progress Summary (19 pts)
*Branch:* `feature/rakhitha/v3-reports` · *Phase:* 13 · *Architecture:* Sections 23.7, 23.9 (ADR-36, ADR-38)

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **US-79** | **Recruit Progress Summary:** As a Recruit (self), Manager or Admin, I open a graphical progress page for a recruit and download it as CSV. | 8 | US-70, V3DATA-02 | **BE:** `ProgressAggregator`, `GET /api/reports/recruit-progress/{id}`, sectioned `RECRUIT_PROGRESS` CSV. **FE:** `/reports/progress/:recruitId` tiles, charts, checklist table. **Test:** figures equal dashboard cards; Recruit limited to self. |
| **V3RPT-01** | **Export PDF (Browser Print):** As a user, Export PDF prints only the report content with a repeated header. | 2 | US-79 | **FE:** `PrintLayout` (`thead` header), `@media print` hides app bar, nav, filters, buttons, banners; charts `skipAnimation`. **Test:** Playwright print-media check. |
| **US-80** | **Team / Manager Rollup:** As a Manager or Admin, I compare my recruits one row each. | 3 | US-79 | **BE:** grouped queries merged by recruit, preview + `TEAM_ROLLUP` CSV. **FE:** preview table; recruit links to Progress Summary. **Test:** no N+1; scope per role. |
| **US-81** | **Open Blockers & High-Severity Issues:** As a Manager or Admin, I see open High/Critical issues and any open issue blocking a task. | 3 | — | **BE:** preview + `OPEN_RISKS` CSV, sort severity then oldest. **FE:** preview table. **Test:** inclusion rule, blocked-task list. |
| **US-82** | **Feedback Themes Summary:** As a Manager or Admin, I see feedback types by start-month cohort and department. | 3 | V3DATA-02 | **BE:** preview + `FEEDBACK_THEMES` CSV, cohort from `recruit_since`. **FE:** preview table. **Test:** percentages, open/closed, cohort boundaries in business zone. |

### Epic 24 — V3 Integration, Verification, Docs & Release (12 pts)
*Branch:* `feature/rakhitha/v3-release` · *Architecture:* Section 23.11

| ID | User Story | Pts | Dependencies | Key Tasks (Backend / Frontend / Tests) |
|---|---|---:|---|---|
| **V3QA-01** | **Cross-Feature E2E & Regression:** checklist AUTO run → tasks → tags → search → charts → Progress Summary print; database matrix. | 5 | All V3 epics | **Test:** permanent Playwright E2E suite in the repo (per role + print-to-PDF layout), Liquibase `020`–`024` on H2/PostgreSQL/MariaDB, V1/V2 regression suite. |
| **V3QA-02** | **README & Document Guide:** As a new reader, the README (retitled *Onboarding Diary — Recruit Onboarding Tracker*) explains what the app does, separates features from the original brief (PDF) from the V2/V3 extensions, shows how to run and deploy it, and maps where to find every document. | 3 | V3QA-01 | **Docs:** `README.md` sections: overview; features — *Original brief* vs *Extensions (V2, V3)* tables; quick start (H2), configuration (env vars), PostgreSQL/MariaDB deployment, build/test commands, edge-proxy note; **Document guide** table linking REQUIREMENTS, ARCHITECTURE, UX + prototypes, PROJECT_PLAN, OPERATIONS, QA_REPORT, release notes, USER_GUIDE. |
| **V3QA-03** | **User Guide:** As a Recruit, Manager or Admin, I have a guide for my role. | 3 | V3QA-01 | **Docs:** `doc/USER_GUIDE.md` with getting started (sign up, verify email, two-factor, password reset) then separate **Recruit**, **Manager** and **Admin** chapters covering every screen and journey in V1–V3 (tasks, board, checklists, search, dashboard charts, reports and PDF, user and reference-data admin); screenshots from the running app. |
| **V3QA-04** | **V3 Release Notes:** As an operator, I know what changed and any upgrade notes. | 1 | V3QA-01 | **Docs:** `doc/RELEASE_NOTES_V3.md` (features, migrations `020`–`024`, backfill gaps, accepted browser-print differences). |

## 14. V3 Risk Register

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| **Contains-search slows on large data** (no index use) | Low | Medium | Scope narrows rows first; max 5 words; `SearchService` interface allows a trigram/external index later (ADR-35). |
| **AUTO checklist failure blocks recruit assignment** | Medium | Medium | Enable validation; deactivating a category used by an enabled checklist is blocked; error names the checklist to fix or disable. |
| **Deadlock between Admin assignment and MANUAL run** | Low | High | One lock order `users` → checklists (ADR-33); concurrency test in US-69. |
| **Backfill gaps** (records before V2 history) | High | Low | Accepted: excluded from trends only; documented in release notes. |
| **Numbers differ between dashboard, report and CSV** | Medium | Medium | Single `ProgressAggregator` (ADR-38); equality tests in US-79. |
| **Browser print differences** | Medium | Low | Accepted (Section 12.4); print-media test on Chromium. |

## 15. V3 Execution & PR Cadence

1. `feature/rakhitha/v3-data` (Epic 18) and `feature/rakhitha/v3-tags` (Epic 19)
2. `feature/rakhitha/v3-search` (Epic 20)
3. In parallel with 1–2: `feature/rakhitha/v3-checklists` (Epic 21; may split into CRUD/duplicate, generation, progress PRs)
4. `feature/rakhitha/v3-analytics` (Epic 22) → `feature/rakhitha/v3-reports` (Epic 23)
5. `feature/rakhitha/v3-release` (Epic 24)
