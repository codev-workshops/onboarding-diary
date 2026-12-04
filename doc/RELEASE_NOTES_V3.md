# Onboarding Diary — V3 Release Notes

Version 3 delivers discovery, reusable department onboarding checklists, interactive dashboard analytics, and management reporting with dedicated print-to-PDF support, while preserving full compatibility with V1 and V2 workflows across H2, PostgreSQL, and MariaDB.

---

## Highlights & New Features

### 1. Event Timestamps & `recruit_since` (Epic 18)
- Added persisted `completed_at` on `tasks` and `published_at` / `resolved_at` on `issues` so analytics charts and resolution-time metrics reflect true lifecycle event dates rather than mutable `updated_at` timestamps.
- Added system-managed `recruit_since` on `users`, automatically populated the first time a recruit is activated with a department and manager (never overwritten on later department/manager transfers).

### 2. Tags on Tasks & Issues + Multi-Tag Filters (Epic 19)
- Tasks and Issues now support normalised tags alongside Notes, with role-scoped autocomplete (`GET /api/tags/suggest`).
- Added multi-tag **Any / All** filtering to the Task Log, Kanban Task Board, Issue Log, and Additional Notes Log.

### 3. Global Search & Dashboard Tag Cloud (Epic 20)
- Added unified Global Search (`/search`, `GET /api/search`) across Tasks, Issues, Feedback, and Notes with role-enforced visibility, record-type tabs, tag filters, and group pagination.
- Added a clickable **Tag Cloud** (`GET /api/dashboard/tags`) on the Dashboard for all roles.

### 4. Onboarding Checklists (Epic 21)
- Admins (all departments) and Managers (their own department) can manage reusable **Onboarding Checklists** (`/checklists`) with ordered task templates, optional estimates, and relative due dates (`dueInDays` computed in the configured business time zone).
- Supports **AUTO** mode (runs automatically when an enabled checklist's department receives a newly activated or transferred recruit with a manager) and **MANUAL** mode (triggered on demand for an eligible recruit).
- Enforces **no duplicate runs** per `(checklist, recruit)` pair, tracks progress by task counts, estimated hours, and logged hours, and adds Checklist Progress cards on the Dashboard, a Checklist filter on the Task Log, and a Checklist column in Task CSV exports.

### 5. Dashboard Analytics Charts (Epic 22)
- Added **Tasks by Category** stacked breakdown (`GET /api/dashboard/categories`) and **Overdue by Days** histogram (`GET /api/dashboard/overdue-buckets`).
- Added time-series **Task Completion Velocity** and **Issue Trend** charts (`GET /api/dashboard/trends`) with Day / Week / Month granularity and an accessible **View as table** toggle.
- Placed a dedicated **Date Range** filter directly above the two time-series charts (defaulting to rolling **Last 12 Months**, with **All Time** and custom From/To options), leaving KPI cards, pie charts, checklists, tag cloud, category breakdown, and overdue sections unaffected above it.

### 6. Management Reports, Progress Summary & Print-to-PDF (Epic 23)
- Added **Recruit Progress Summary** (`/reports/progress/:recruitId`, `GET /api/reports/recruit-progress/{recruitId}`) with a dedicated A4 print-to-PDF layout (`PrintLayout` + `print.css`).
- Added **Team / Manager Rollup** (`GET /api/reports/team-rollup`), **Open Blockers & High-Severity Issues** (`GET /api/reports/open-risks`), and **Feedback Themes Summary** (`GET /api/reports/feedback-themes`) for Managers and Admins.
- Added CSV export support (`GET /api/reports/export?type=...&format=CSV`) for all four report types (`RECRUIT_PROGRESS`, `TEAM_ROLLUP`, `OPEN_RISKS`, `FEEDBACK_THEMES`).
- Enforced strict role and privacy boundaries: draft records and private notes are excluded; Manager-scoped reports filter records by the manager recorded on each entry so current managers do not see closed historical records from a recruit's previous manager; current-only recruit lookup (`current_only=true`) keeps disabled current direct reports selectable while excluding former reports.

### 7. Verification & Documentation (Epic 24)
- Added permanent cross-feature backend regression (`V3ReleaseRegressionIntegrationTest`) verified across H2, PostgreSQL, and MariaDB.
- Added permanent Playwright E2E and Chromium A4 print-to-PDF verification suite (`frontend/e2e/v3-e2e.spec.ts`).
- Added role-based User Guide (`doc/USER_GUIDE.md`) with live screenshots and updated `README.md`.

---

## Database Migrations (`020`–`024`)

Liquibase applies the following V3 changesets automatically on startup (verified on H2, PostgreSQL 16, and MariaDB 11):

| Changeset | Summary |
|---|---|
| `020-event-timestamps.yaml` | Adds `tasks.completed_at`, `issues.published_at`, `issues.resolved_at`, supporting manager/timestamp indexes, and best-effort backfill from existing records. |
| `021-recruit-since.yaml` | Adds `users.recruit_since` and backfills existing active recruits from their creation date. |
| `022-task-issue-tags.yaml` | Creates `task_tags` and `issue_tags` tables with composite primary keys and tag indexes. |
| `023-checklists.yaml` | Creates `checklists` (unique `(department_id, name_key)`) and `checklist_items` tables with indexes. |
| `024-checklist-runs.yaml` | Creates `checklist_runs` (unique `(checklist_id, recruit_id)`) and adds nullable `tasks.checklist_run_id` foreign key and index. |

### Known Backfill Gaps for Pre-V3 Data
- **`tasks.completed_at` & `issues.resolved_at`:** For tasks already `COMPLETED` or issues already `RESOLVED` before V3, migration `020` backfills from `updated_at` (or `entry_date` where needed). If a pre-V3 record was edited after completion/resolution, its historical bucket in time-series charts reflects that last update date.
- **`issues.published_at`:** For pre-V3 published issues, migration `020` backfills from `created_at` (earliest known timestamp).
- **`users.recruit_since`:** For recruits already active before V3, migration `021` backfills from `created_at` (date portion) because exact activation timestamps were not recorded in V1/V2. All recruits activated on V3 record the exact activation date in the configured business time zone.

---

## Accepted Browser-Print Differences (`Recruit Progress Summary`)

The **Recruit Progress Summary** uses native browser printing (`window.print()`) with `@media print` CSS and a semantic `<table class="print-layout">` repeating `<thead>` header rather than server-side PDF rendering:

- **Chromium (Chrome / Edge):** Full support for `@page { size: A4; margin: 14mm; }`, repeating `<thead>` across page breaks, `break-inside: avoid` on metric/table sections, and exact background colours when *Background graphics* is enabled (verified automatically by Playwright `page.pdf()`).
- **Firefox:** Respects `@media print` chrome hiding and repeating table headers; default browser print headers/footers (URL, date, page number) depend on the user's print dialog settings and may differ slightly in vertical margin from Chromium.
- **Safari:** Respects `@media print` chrome hiding and A4 pagination; repeating `<thead>` behaviour across multi-page tables and background colour printing depend on Safari's *Print backgrounds* option and WebKit pagination heuristics.
