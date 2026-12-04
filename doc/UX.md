# Onboarding Diary Application — UX Specification & User Journeys

**Status:** Approved (Finalized for Development)  
**Requirements Baseline:** [`doc/REQUIREMENTS.md`](./REQUIREMENTS.md)  
**Architecture Baseline:** [`doc/ARCHITECTURE.md`](./ARCHITECTURE.md)  
**Interactive Clickable Prototype:** [`doc/ux-prototype.html`](./ux-prototype.html) *(self-contained — open directly in any browser or view inline in Devin)*

---

## 1. UX Principles & Design System (MUI Light Corporate Theme)

### 1.1 Visual Language & Palette
- **Theme:** Clean corporate **Material UI (MUI v6)** light theme designed for high scanability and zero visual clutter.
  - **Primary:** Deep Indigo (`#1E3A8A` / `#2563EB`) for primary actions, active navigation, and focus rings.
  - **Surface & Background:** Soft neutral canvas (`#F8FAFC`), crisp elevated white cards/tables (`#FFFFFF`), subtle borders (`#E2E8F0`).
  - **Typography:** Inter / Roboto system stack; tabular numerals (`font-variant-numeric: tabular-nums`) on all Dashboard stat cards and table dates/counts.
- **Semantic Status, Priority & Severity Chips (User-Friendly Display Labels):**
  - Backend enum codes remain canonical in REST payloads, while the UI always renders clean human-readable labels (e.g., `SHARED_WITH_MANAGER` → **Shared**, `PRIVATE` → **Private**, `IN_PROGRESS` → **In Progress**, `TODO` → **To Do**, `DRAFT` → **Draft**).
  - **Lifecycle Statuses:**
    - `Draft` / `Private` → Neutral outline chip with lock icon (clearly private to Recruit)
    - `To Do` / `Open` / `Submitted` / `Shared` → Soft Blue chip (published / visible to Manager)
    - `In Progress` → Soft Amber chip
    - `Completed` / `Resolved` → Soft Green chip (terminal / frozen)
    - `Closed` → Slate chip with lock icon (terminal / frozen)
  - **Task Priority:** `Low` (Slate), `Medium` (Amber), `High` (Red-Orange)
  - **Issue Severity:** `Low` (Slate), `Medium` (Amber), `High` (Orange), `Critical` (Red)
  - **Feedback Type:** `Positive` (Green), `Suggestion` (Blue), `Concern` (Red-Orange)

### 1.2 Navigation Shell & Responsive Behavior
- **Desktop (`md+`, ≥ 900px):** Persistent **240px left sidebar** + **56px top AppBar** showing the current page title, active user name + Role chip (`PENDING`, `RECRUIT`, `MANAGER`, `ADMIN`), Account link, and Sign Out button.
- **Mobile & Tablet (`xs` / `sm`, < 900px):** Top AppBar gains a hamburger icon opening the sidebar as a temporary slide-over MUI `Drawer`. Filter bars stack cleanly; tables scroll horizontally with sticky first column (`Title` / `Subject` / `Name`).
- **Filter Bar Layout & Multi-Select Toggle Pills:**
  - Filter bars above tables (Task Log, Issue Log, Feedback, Additional Notes, Manage Users) are **left-aligned** with compact inline controls and tight spacing (`gap: 8px`) — never stretched across the full width with large gaps between fields.
  - Categorical enum filters (**Status**, **Priority**, **Severity**, **Feedback Type**, and **Role / Account Status** on Manage Users) use **multi-select segmented toggle button groups** (MUI non-exclusive `ToggleButtonGroup` with an `All` pill + clickable pills supporting multiple simultaneous selections) rather than dropdowns. Backend list endpoints accept multi-value query params (e.g., `?status=TODO,IN_PROGRESS&priority=HIGH,MEDIUM`).
- **Table Pagination (All List Pages):**
  - Every table page (**Task Log**, **Issue Log**, **Feedback**, **Additional Notes**, **Manage Users**) renders an MUI `TablePagination` footer directly below the table with **Rows per page** selector (default **20**, options `10`, `20`, `50`), **showing X–Y of Z** range indicator, and **Previous / Next** page controls backed by server-side `Pageable` (`GET /api/... ?page=&size=&sort=`).
  - Changing any filter or search query resets `page` to `0`.
  - Inline **Export CSV** exports the **entire filtered result set** across all pages (not only the currently visible page).
- **Create & Detail Pattern:**
  - **Create:** Slide-over **Right Drawer** (520px desktop, full-screen mobile) over the list tables so Recruits never lose their active filter bar when adding a new entry.
  - **Detail & Edit:** Dedicated **Detail Pages** (`/tasks/:id`, `/issues/:id`, `/feedback/:id`, `/notes/:id`) reachable by clicking directly on any record in the Task Log, Issue Log, Feedback, Additional Notes, or Dashboard Recent Entries feed. Each detail page shows a breadcrumb back to its log, full metadata (owner, stamped department & manager, status, priority/severity/type, `@Version`), inline editing for Recruits (read-only for terminal states and for Managers/Admins), and explicit lifecycle action buttons.
  - **Confirmation Modals:** Destructive or irreversible actions (Publish, Resolve, Submit, Share with Manager, Close, Delete Draft/Private, Sign Out All Sessions, Disable Manager Handover) use focused confirmation modals.

---

## 2. User Journeys by Role

### 2.1 `PENDING` User Journey (New Self-Registered User)

```mermaid
flowchart LR
    A["/signup\nEnter Name, Email, Password"] -->|"POST /api/auth/signup"| B["Auto Sign-In\nRedirect to /account"]
    B --> C["Pending Activation Banner\n'Waiting for Admin to assign role & department'"]
    C --> D["Allowed Actions:\nEdit Name & Start Date\nChange Password\nSign Out All Sessions\nSign Out"]
    C -.->|"Attempt /dashboard or /tasks"| E["Route Guard Redirects to /account\n+ Info Banner (403 on API)"]
    C -->|"Admin assigns role"| F["Next load/refresh unlocks\nRecruit / Manager / Admin shell"]
```

- **Key UX touchpoints:**
  - Left sidebar shows only **Account** (other items hidden so `PENDING` users don't hit dead links).
  - Prominent info banner at the top of `/account` explains *why* other pages are locked and what happens next.

---

### 2.2 `RECRUIT` User Journey (Daily Onboarding Diary)

```mermaid
flowchart TD
    L["/login"] --> D["/dashboard\nCompletion %, Priority & Severity Breakdown, Recent Entries"]
    D --> T["/tasks\nCreate DRAFT or TODO → Publish → In Progress → Completed"]
    D --> I["/issues\nCreate DRAFT or OPEN → In Progress → Resolved (resolution_notes req.)"]
    D --> F["/feedback\nCreate DRAFT → Submit → Close"]
    D --> N["/notes\nCreate PRIVATE (up to 20 tags) → Share with Manager → Close"]
    D --> R["/reports\nCombined / Entity CSV Export by Date Range"]
    T & I & F & N -->|"Inline Export CSV"| CSV["Download CSV\n(exact UI table columns & active filters)"]
```

- **Key UX touchpoints:**
  - **Privacy clarity:** `DRAFT` and `PRIVATE` items display an explicit lock badge (*"Private — only visible to you"*).
  - **One-way confirmation dialogs:** Publishing out of `DRAFT`, clicking **Share with Manager** on a Note, and clicking **Close** on Feedback/Notes always show a confirmation dialog explaining the action cannot be undone and that published/shared items cannot be deleted.
  - **State-driven controls:** Status dropdown/action buttons only offer valid next states; Delete button is shown **only** while `DRAFT` / `PRIVATE`; terminal states (`Completed`, `Resolved`, `Closed`) render the Detail Page in read-only mode with a *"Frozen / Read-only"* banner.
  - **Issue resolution guard:** Selecting `RESOLVED` reveals and marks `resolution_notes` required immediately in the form (Zod validation) before the request is sent.

---

### 2.3 `MANAGER` User Journey (Read-Only Oversight & Reporting)

```mermaid
flowchart TD
    L["/login"] --> D["/dashboard\nAssigned Recruits Aggregate + Recruit Filter Dropdown"]
    D --> V["/tasks, /issues, /feedback, /notes\nRead-Only Tables (Published/Shared Only)"]
    V -->|"Click record"| DR["Read-Only Detail Page\n(/tasks/:id, /issues/:id, /feedback/:id, /notes/:id)"]
    V -->|"Search Recruit (name/email) & Filter"| CSV1["Inline Export CSV\n(matching active table columns & filters)"]
    D --> R["/reports\nSearchable Recruit Selector (1 Recruit or All) + Date Range + Type → Download CSV"]
```

- **Key UX touchpoints:**
  - Every log screen, Dashboard, and `/reports` includes a **Recruit column** and a **searchable Recruit autocomplete dropdown** (MUI `Autocomplete` with free-text filtering by recruit **name or email**), scoped to the Manager's assigned recruits.
  - Clicking any record opens its dedicated read-only Detail Page (`/tasks/:id`, `/issues/:id`, `/feedback/:id`, `/notes/:id`).
  - `DRAFT` and `PRIVATE` records never appear anywhere in counts, tables, tag filters, or CSV exports.
  - No `+ New`, `Edit`, `Delete`, `Share`, or `Close` controls are rendered.

---

### 2.4 `ADMIN` User Journey (Activation, Handover & Org-Wide Oversight)

```mermaid
flowchart TD
    L["/login"] --> D["/dashboard\nOrg-Wide Stats + Pending Users Alert Card"]
    D -->|"Click Pending Accounts Card"| AU["/admin/users (Manage Users)\nSearch by Name/Email + Multi-Select Role & Status Pills\nDepartment Filter + 20/page Pagination"]
    AU -->|"Edit User"| EM["Edit User Modal\nAssign Role, Department, Optional Manager\n(Blank = least-reports auto-assign)\nCheckbox: Transfer non-closed items on Manager change"]
    AU -->|"Disable Manager"| HM["Disable Manager Handover Modal\nShows active recruits & non-closed item counts\nSelect Active Same-Dept Replacement Manager\nAtomic 1-click handover + disable"]
    AU -->|"Disable/Demote Sole Admin"| LG["Inline Guard Notice\nLast Active Admin Cannot Be Demoted or Disabled"]
    D --> O["Org-Wide Read-Only Logs & /reports CSV Export\n(Filterable by Department & Recruit)"]
```

- **Key UX touchpoints:**
  - **Zero-dead-end Manager disablement:** Clicking **Disable** on a Manager first fetches `GET /api/admin/users/{id}/handover-summary`. If active recruits or non-closed items exist, the modal shows the exact counts (*e.g., "2 active recruits, 7 non-closed records"*) and requires selecting an active same-department replacement Manager before enabling the confirm button (or explains that another active Manager must be added/enabled first).
  - **First-Manager auto-claim feedback:** When activating/enabling the first active Manager in a department, a confirmation toast notes how many unassigned recruits/records were automatically claimed.

---

## 3. Screen Inventory, Layouts & Table Column Parity

> **Table Compactness, Tooltips & CSV Export Parity Rule:**
> - **Table View:** Long-text columns (`Description`, `Resolution Notes`, `Details`, `Content`) render **compactly** (single-line ellipsis truncation) so tables stay clean and scannable, with an MUI **`Tooltip`** displaying the full text on hover.
> - **Detail Page:** Clicking any record opens its dedicated Detail Page (`/tasks/:id`, `/issues/:id`, `/feedback/:id`, `/notes/:id`) showing full untruncated content.
> - **Inline CSV Export:** Exports the **exact same columns** as the table with **full untruncated content** across **all matching rows on all pages** (ignoring UI pagination).

| Screen / Route | Accessible Roles | Layout & Key Elements | Table Columns (= Inline CSV Columns) |
|---|---|---|---|
| **Login (`/login`)** | Public | Centered card: Email, Password, Sign In button, link to `/signup`, inline generic error alert on failure. | — |
| **Sign Up (`/signup`)** | Public | Centered card: Full Name, Email, Password (policy helper: ≥8 chars, 1 letter, 1 number), Confirm Password, Create Account button. | — |
| **Account (`/account`)** | All authenticated (incl. `PENDING`) | Pending activation banner (if `PENDING`); Profile card (read-only Email, Role, Department, Manager; editable Name & Start Date); Change Password card (Current, New, Confirm); Session Security card (**Sign Out All Sessions** button with confirmation calling `POST /api/account/revoke-sessions`). | — |
| **Dashboard (`/dashboard`)** | `RECRUIT`, `MANAGER`, `ADMIN` | Scope filter bar (Manager: searchable Recruit autocomplete by name/email; Admin: Department + searchable Recruit autocomplete); Admin **Pending Accounts** KPI stat card (always visible, clickable to Manage Users filtered to Pending) + alert banner when >0 — *V2: moves to a System row above the scope filter bar together with the other filter-independent counters (`doc/REQUIREMENTS.md` Section 11.17)*; 4 core KPI stat cards (Tasks + completion % bar, Open Issues, Feedback, Notes — with Recruit draft sub-counts); **Tasks by Priority** (`Low`/`Medium`/`High`) & **Open Issues by Severity** (`Low`/`Medium`/`High`/`Critical`) pie charts with count legends (`doc/REQUIREMENTS.md` Section 11.18); **Recent Entries** feed (clicking any row opens its detail page). | — |
| **Task Log (`/tasks`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Left-aligned filter bar: multi-select segmented pills for **Status** (`All`, `Draft`, `To Do`, `In Progress`, `Completed`) & **Priority** (`All`, `High`, `Medium`, `Low`), Category select, Date From/To, plus searchable **Recruit name/email** autocomplete for Manager/Admin; **Export CSV**, `+ New Task` (Recruit). Clicking any record opens `/tasks/:id`. *V2: `Blocked` status pill; **List / Board** toggle; `+ New Task` for Managers (Assignee picker); overdue due date in red; Recruit filter matches the assignee.* | `Date`, `Title`, `Category`, `Priority`, `Status`, `Description` *(+ `Recruit` for Manager/Admin; V2: + `Due`, `Created by`)* |
| **Task Detail (`/tasks/:id`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Breadcrumb back to Task Log; Status/Priority/Version (`vN`) header; metadata (Owner — *V2: Creator & Assignee* —, Department, Manager, Date); editable Title, Category, Priority, Description for Recruit (frozen read-only when `Completed` or for Manager/Admin); valid next-state action buttons (`Publish`, `Start`, `Complete`) & Draft-only `Delete`. *V2: **Linked issues** panel with **Link issue** (existing or new) and Unlink; Blocked banner; overdue due date in red.* | — |
| **Issue Log (`/issues`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Left-aligned filter bar: multi-select segmented pills for **Status** (`All`, `Draft`, `Open`, `In Progress`, `Resolved`) & **Severity** (`All`, `Critical`, `High`, `Medium`, `Low`), Date From/To, plus searchable **Recruit name/email** autocomplete for Manager/Admin; **Export CSV**, `+ New Issue` (Recruit). Clicking any record opens `/issues/:id`. | `Date`, `Title`, `Severity`, `Status`, `Description`, `Resolution Notes` *(+ `Recruit` for Manager/Admin)* |
| **Issue Detail (`/issues/:id`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Breadcrumb back to Issue Log; Status/Severity/Version header; editable fields for Recruit; mandatory `resolution_notes` field enforced when moving to `Resolved`; read-only frozen banner once `Resolved` (and read-only for Manager/Admin); Draft-only `Delete`. *V2: **Linked tasks** panel with **Link task**, **New task**, and Unlink while the issue is not Resolved (Section 11.20.3).* | — |
| **Feedback (`/feedback`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Left-aligned filter bar: multi-select segmented pills for **Type** (`All`, `Positive`, `Suggestion`, `Concern`) & **Status** (`All`, `Draft`, `Submitted`, `Closed`), Date From/To, plus searchable **Recruit name/email** autocomplete for Manager/Admin; **Export CSV**, `+ New Feedback` (Recruit). Clicking any record opens `/feedback/:id`. | `Date`, `Subject`, `Type`, `Status`, `Details` *(+ `Recruit` for Manager/Admin)* |
| **Feedback Detail (`/feedback/:id`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Breadcrumb back to Feedback; Type/Status/Version header; editable Subject, Type, Details while `Draft`/`Submitted`; explicit **Submit Feedback** and **Close Feedback** buttons with confirmation dialogs; Draft-only `Delete`; read-only when `Closed` or for Manager/Admin. | — |
| **Additional Notes (`/notes`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Left-aligned filter bar: multi-select segmented pills for **Status** (`All`, `Private`, `Shared`, `Closed`), `Tag` input, Date From/To, plus searchable **Recruit name/email** autocomplete for Manager/Admin; **Export CSV**, `+ New Note` (Recruit). Clicking any record opens `/notes/:id`; clicking a tag chip filters by tag. | `Date`, `Title`, `Status`, `Tags`, `Content` *(+ `Recruit` for Manager/Admin)* |
| **Note Detail (`/notes/:id`)** | `RECRUIT` (R/W), `MANAGER`/`ADMIN` (RO) | Breadcrumb back to Additional Notes; Status/Version header; editable Title, Content, and multi-tag chip editor (up to 20 lowercase tags ≤30 chars) while `Private`/`Shared`; explicit **Share with Manager** & **Close Note** buttons (never toggles) with confirmation dialogs; Private-only `Delete`; read-only when `Closed` or for Manager/Admin. | — |
| **Reports (`/reports`)** | `RECRUIT`, `MANAGER`, `ADMIN` | Single focused card: Report Type (`Tasks`, `Issues`, `Feedback`, `Combined`), Date Range (`From` – `To`, validates `From <= To`), **searchable Recruit name/email autocomplete** (Manager: All My Recruits or specific; Admin: All or specific; Recruit: Self), optional checkboxes (`Include Shared Notes` for Combined; `Include Own Drafts` for Recruit only), **Download CSV** primary button. | Single-type: matches table columns above. `COMBINED`: `Entry Type`, `Date`, `Recruit`, `Title / Subject`, `Category / Type / Severity`, `Priority`, `Status`, `Details / Content`, `Tags / Resolution Notes`. |
| **Departments (`/admin/departments`)** *(V2)* | `ADMIN` only | Name/Code search + Status pills (`All`, `Active`, `Inactive`); **Create** button; row actions **Edit**, **Deactivate / Reactivate**, **Delete** (enabled only when unused; tooltip explains why otherwise). See `doc/REQUIREMENTS.md` Section 11.19. | `Name`, `Code`, `Status`, `Users`, `Actions` |
| **Task Categories (`/admin/task-categories`)** *(V2)* | `ADMIN` only | Name/Code search, Scope filter (`Global` / department), Status pills; **Create** button; row actions as Departments. | `Name`, `Code`, `Scope`, `Status`, `Tasks`, `Actions` |
| **Manage Users (`/admin/users`)** | `ADMIN` only | Left-aligned filter bar: **Name / Email search box** (`q` filter), multi-select segmented pills for **Role** (`All`, `Pending`, `Recruit`, `Manager`, `Admin`) and **Account Status** (`All`, `Active`, `Disabled`), plus Department filter. Table rows have **Edit** (Role/Department/Manager + optional `transfer_open_items`) and **Disable / Re-enable** (opens Manager Handover modal when applicable). *V2: list only — rows open **User Account Detail**; all row actions move there (Section 11.21).* | `Name`, `Email`, `Role`, `Status`, `Department`, `Manager`, `Start Date`, `Actions` |
| **User Account Detail (`/admin/users/:id`)** *(V2)* | `ADMIN` only | Breadcrumb back to Manage Users; sections **Account**, **Role & assignment** (Save), **Security** (2FA status, policy, recovery codes left, password changed, temporary password, last revocation; **Set password**, **Reset two-factor**), and **Disable / Re-enable**. `EMAIL_VERIFICATION` accounts show the deadline with **Resend verification link** and **Delete** only. See `doc/REQUIREMENTS.md` Section 11.21. | — |
| **Login steps (`/login`, `/login/enroll`, `/login/change-password`)** *(V2)* | Unauthenticated | Code step (TOTP or recovery code), forced TOTP enrollment (QR + setup key → code → 10 recovery codes), and forced **Set New Password** for temporary passwords; challenge token in memory only. See `doc/REQUIREMENTS.md` Sections 11.3, 11.13. | — |
| **Forgot / Reset Password (`/forgot-password`, `/reset-password`)** *(V2)* | Unauthenticated | Email form with generic reply; reset page validates the link first, asks for TOTP/recovery code only if enrolled. Section 11.12. | — |
| **Verify Email (`/verify-email`)** *(V2)* | `EMAIL_VERIFICATION` (signed in) | Re-enter password to verify; expired/invalid link state with **Resend**. Section 11.7. | — |
| **Notifications (`/admin/notifications`)** *(V2)* | `ADMIN` only | Unacknowledged / All pills, Acknowledge, Acknowledge all, Delete; nav count badge. Section 11.8. | `Time`, `Type`, `Description`, `Acknowledged` |
| **Task Board (`/tasks/board`)** *(V2)* | `RECRUIT` (drag), `MANAGER`/`ADMIN` (RO, Recruit filter) | Columns Drafts (Recruit only), To Do, In Progress, Blocked, Completed; drop on Blocked opens the link dialog; Overdue badge on cards; scrolls sideways on narrow screens. Section 11.20.7. | — |

---

## 4. Validation, Error, Empty & Concurrency UX Patterns

1. **Proactive Client-Side Validation (React Hook Form + Zod):**
   - Required text fields validate non-empty after trimming (no artificial minimum character limits) and show live character counters near max lengths (`150`, `4,000`, `10,000`).
   - Conditional rules validate immediately before submission (`date_from <= date_to`, `resolution_notes` required when `status === 'RESOLVED'`, max 20 tags / 30 chars per tag).
2. **Human-Readable Server Errors:**
   - Every business-rule or state-machine `400`/`409` response displays the server's `error.message` cleanly in an inline MUI `Alert` on the active Detail Page, create drawer, or modal (or snackbar for table actions), mapping `error.details[].field` onto individual form inputs.
3. **Optimistic Locking (`409 OPTIMISTIC_LOCK_CONFLICT`):**
   - If another tab or Admin modified the record since it was opened (checked on every `PATCH` and state-transition `POST`), the Detail Page or modal shows a clear warning banner: *"This record was updated elsewhere. Reload the latest version before saving."* with a **Reload Latest** button.
4. **Session Revocation & Account Disablement:**
   - On `401 SESSION_REVOKED` or `403 ACCOUNT_DISABLED`, the Axios interceptor clears local auth state, redirects to `/login`, and displays a clear banner (*"Your session was signed out"* or *"Your account has been disabled. Please contact an administrator."*).
5. **Empty & Loading States:**
   - Tables show MUI skeleton rows while loading and purposeful empty states (e.g., *"No tasks match your filters — Clear filters"* or *"Start your onboarding diary by creating your first task"* for Recruits).

---

## 5. Interactive Clickable Prototype

An interactive, self-contained HTML prototype covering **all 4 roles**, **all 10 screens**, **all drawers/modals**, and **live state-machine & validation interactions** is provided at [`doc/ux-prototype.html`](./ux-prototype.html).

Use the **Role Switcher** in the prototype's top bar (`Pending`, `Recruit`, `Manager`, `Admin`, plus `Login / Sign Up`) to click through every user journey and screen before implementation begins.

**V2 mockups:** [`doc/ux-v2-prototype.html`](./ux-v2-prototype.html) maps every changed V1 → V2 journey and has clickable mockups of each new or changed screen (sign-in and two-factor, password reset, email verification, Admin dashboard, notifications, users, reference data, tasks, board, and linked records).

---

## 6. V3 UX Changes *(approved; specs in REQUIREMENTS Section 12)*

Clickable mockups: [`doc/ux-v3-prototype.html`](./ux-v3-prototype.html). Layout, components and pie-chart styling follow the V2 prototype.

### 6.1 New and changed journeys

| Journey | Roles | Change |
|---|---|---|
| Set up a checklist | Manager (own department), Admin | New **Checklists** nav item → list → editor (header + ordered task-template rows). **Enable** is blocked with an inline error until every row is valid; **Delete** is disabled once the checklist has runs. |
| Copy a checklist | Admin | **Duplicate** button on the checklist detail page (opened from the Checklists list) → dialog: target department + name, and a Categories table (Kept / Matched by name / Missing). A checkbox **Also create missing categories in the target department** creates them; otherwise those rows need a new category before enabling. Copy is created disabled with no runs. |
| Assign a recruit (AUTO) | Admin | User Account Detail → Role & assignment: when the recruit first gets a department and Manager, an info banner lists the AUTO checklists that Save will run and their task counts. |
| Generate a checklist (MANUAL) | Manager, Admin | **Generate for recruit** button on the checklist detail page (enabled MANUAL checklists only) → dialog with a searchable Recruit picker (already-run recruits shown disabled) and a confirmation stating the task count, creator and due-date start. |
| Track checklist progress | All | Recruit dashboard **My checklists** cards (tasks, estimated hours done, hours logged, overdue, View tasks). Checklist **Runs** tab with one row per recruit. Manager/Admin dashboards show the cards for the selected recruit. |
| Tag tasks and issues | Recruit; creator for Manager/checklist tasks | Tag chip editor with suggestions on Task and Issue detail. Tags column plus multi-tag filter with **Any / All** on Tasks, Board, Issues and Notes. |
| Search | All | Search bar at the top of every dashboard → **Search results** page (`/search?q=`) with its own search bar, Type pills with counts, Recruit filter (Manager/Admin), Department filter (Admin), and results grouped by type with paging. |
| Tag cloud | All | **Tags** card on every dashboard (top 30, five font sizes, alphabetical); clicking a tag opens Search results filtered by it. |
| Analytics charts | All | Below the pie charts: **Tasks by category** (top 10 + Other, **View all categories**) and **Overdue by days** sit above the date filter (unaffected by it). Directly below them sits the **date-range filter** (default **Last 12 months**, plus **All time** and custom From/To), governing only the two time-series charts below it: **Task completion velocity** and **Issue trend** (Day / Week / Month selector in the card header). Every card has **View as table**; partial periods are marked `*`. |
| Full category breakdown | All | Decision: its **own page** (`/dashboard/categories`), a sortable table carrying the dashboard filters, with Back to dashboard. A page (not a dialog) can scroll, sort and be bookmarked. |
| Management reports | Manager, Admin; Recruit own summary | Reports page type picker gains the four reports; Team rollup, Open risks and Feedback themes show a preview table above **Download CSV**. Clicking a recruit in the rollup opens their Progress summary. |
| Recruit progress summary | All | Graphical page (`/reports/progress/:recruitId`) with tiles, charts and checklist table; **Download CSV** and **Export PDF** (browser print). |

### 6.2 New screens

| Screen | Roles | Layout |
|---|---|---|
| **Checklists (`/checklists`)** | Manager, Admin | Status pills (`All`, `Enabled`, `Disabled`), Mode pills, Department filter (Admin); columns `Name`, `Department`, `Mode`, `Status`, `Rows`, `Runs`; row action **Runs**; the name opens the detail page. |
| **Checklist editor (`/checklists/:id`)** | Manager, Admin | Header actions **Generate for recruit** (enabled MANUAL), **Duplicate** (Admin), **Delete**, **Save**. Tabs **Details** / **Runs**. Header card (Name, Department, Mode, Enabled switch, Description); Task templates table (`#`, `Title`, `Category`, `Priority`, `Due in (days)`, `Estimate (h)`) with Add row, reorder and edit. |
| **Search results (`/search`)** | All | See 6.1. |
| **All categories (`/dashboard/categories`)** | All | Columns `Category`, `Scope`, `Total`, `To Do`, `In Progress`, `Blocked`, `Completed`, `% done`. |
| **Recruit progress summary (`/reports/progress/:recruitId`)** | All (Recruit: self only) | Report header (recruit, department, Manager, Recruit since, range, generated at); tiles; Tasks by category, Tasks by priority, Issues by severity/status + average days to resolve, Feedback by type; Checklist progress table. |

### 6.3 Print layout (Export PDF)

- **Export PDF** calls `window.print()`; the user saves as PDF from the browser dialog.
- A `@media print` stylesheet hides the app bar, nav drawer, filters, buttons, banners and snackbars, and removes page padding.
- The report header repeats on each printed page; cards avoid page breaks inside (`break-inside: avoid`); charts render without animation.
- A4/Letter portrait; slight differences between browsers are accepted.
