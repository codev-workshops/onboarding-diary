# Onboarding Diary Application — Detailed Requirements Specification

**Status:** Approved (Finalized for Architecture & UX)  
**Source Brief:** [`doc/reference/Onboarding_Diary_App_Requirements.pdf`](./reference/Onboarding_Diary_App_Requirements.pdf)  
**Scope Precedence:** Where any elaboration conflicts with the original PDF brief, **the PDF brief takes precedence**. V1 stays tightly aligned to the PDF brief, adding only essential operational controls (such as draft privacy, password change, and safe role activation). Broader enhancements are captured in the **V2 / Step 3 Extension Backlog**.

---

## 1. Product Overview

The **Onboarding Diary Application** is a responsive web application enabling new recruits to document their onboarding journey across four structured categories — **Tasks**, **Issues**, **Feedback**, and **Additional Notes** — while giving **Managers** read-only visibility and downloadable CSV reports for the recruits they oversee, and giving **Admins** user/department management alongside full read-only visibility and reporting across all non-private data.

---

## 2. User Roles, Scoping & Permissions (V1)

### 2.1 Roles

| Role | Description | Access Scope |
|---|---|---|
| `PENDING` | Default state immediately after self-registration, before an Admin assigns a role. | Own Account / Profile page only (view/edit name & start date, change password, logout). Blocked from all other screens and APIs. |
| `RECRUIT` | New hire documenting their onboarding. | Full CRUD on own Tasks, Issues, Feedback, and Additional Notes (subject to one-way publish/share rules); own Dashboard; own CSV Reports. |
| `MANAGER` | Oversees assigned recruits within a department. | Read-only view of published Tasks, Issues, Feedback, and shared Additional Notes where `record.manager_id == manager.id`; Manager Dashboard; CSV Reports for one or all assigned recruits. |
| `ADMIN` | System administrator. | Manages user roles, departments, and manager assignments; read-only view of all published/shared entries across all departments; Admin Dashboard; CSV Reports for any recruit or all recruits. |

### 2.2 Account Bootstrapping, Account Status & Safety Guards

- **Initial Admin:** The system seeds at least one initial `ADMIN` account on first boot (configurable via environment/seed setup) so the application is immediately usable.
- **Account Status (`ACTIVE` / `DISABLED`):** Admins can disable and re-enable user accounts. Disabled users cannot log in and any active sessions are invalidated immediately.
- **Last-Admin Lockout Guard:** An Admin cannot demote **or disable** themselves or another Admin if doing so would leave zero active `ADMIN` accounts in the system (HTTP `409 Conflict`).
- **Self-Registration (V1):** Open self-signup with email, password, and full name creates an account in the `PENDING` state (`ACTIVE` account status). No Admin "Create User" form is required in V1 because Recruits, Managers, and Admins can self-register and be promoted by an Admin.

### 2.3 Department & Manager Scoping Rules (V1)

- **Departments:** Every activated user (`RECRUIT`, `MANAGER`, `ADMIN`) is assigned a `department` by an Admin when their role is assigned. A department may have **multiple Managers**.
- **Same-Department Rule:** A Recruit's assigned `manager` must be an **active (`ACTIVE`)** user holding the `MANAGER` role in the **same department** as the Recruit. Disabled managers are excluded from both manual selection and auto-assignment.
- **Optional Manual Assignment + Auto-Assignment Fallback:**
  - When an Admin assigns a user the `RECRUIT` role and a `department`, selecting a `manager` is **optional**.
  - If the Admin omits `manager`, the system automatically assigns the **active** `MANAGER` in that department with the **fewest currently assigned active recruits** (if multiple Managers are tied, the system picks whichever tied Manager the query returns first).
  - If no active `MANAGER` exists in that department yet, `manager_id` remains `NULL` (unassigned). As soon as the **first active `MANAGER`** is added (or re-enabled) in that department, all `ACTIVE` recruits in that department with `manager_id IS NULL` — along with any of their non-closed published/shared Tasks, Issues, Feedback, and Notes that have `manager_id IS NULL` — are **automatically assigned** to that Manager.
  - Admins can explicitly set or change a Recruit's `manager` within the same department at any time. When changing a Recruit's manager, the Admin has an **optional checkbox/flag (`transfer_open_items`)** to also move all of that recruit's **non-closed** published/shared records (`TODO`/`IN_PROGRESS` Tasks, `OPEN`/`IN_PROGRESS` Issues, `SUBMITTED` Feedback, `SHARED_WITH_MANAGER` Notes) to the new manager; already closed/completed records stay with the original manager.
- **Manager Disablement & Handover Invariant:**
  - A disabled Manager **cannot** have any non-disabled (`ACTIVE`) recruits assigned to them, nor any **non-closed** published/shared Tasks (`TODO`, `IN_PROGRESS`), Issues (`OPEN`, `IN_PROGRESS`), Feedback (`SUBMITTED`), or Additional Notes (`SHARED_WITH_MANAGER`) stamped with their `manager_id`.
  - When disabling a Manager who has active recruits or non-closed records, the Admin selects an **active replacement Manager** in the same department; the system atomically reassigns all active recruits and moves all non-closed published/shared Tasks, Issues, Feedback, and Notes to the replacement Manager, then disables the account.
  - Attempting to disable a Manager while active recruits or non-closed records remain without providing a valid active replacement Manager (or when no other active Manager exists in that department) is rejected with `409 Conflict`.
  - Already closed/completed records (`COMPLETED` Tasks, `RESOLVED` Issues, `CLOSED` Feedback, `CLOSED` Notes) and disabled recruits' historical records remain anchored to the disabled Manager for audit history.
- **Record-Level Department & Manager Stamping (V3 / Future Design Provision):**
  - While a Task, Issue, or Feedback is in `DRAFT`, or an Additional Note is `PRIVATE`, its `manager_id` is `NULL` (and it is completely invisible outside the recruit).
  - The moment a Task, Issue, or Feedback leaves `DRAFT`, or an Additional Note transitions to `SHARED_WITH_MANAGER`, the system stamps the recruit's current `department_id` and `manager_id` onto that record.
  - **Design justification:** In any real organization, recruits and managers eventually move across departments or teams. Although voluntary cross-department transfers and manager moves are **out of scope for V1 and V2 (V3 / Future)**, stamping `department_id` and `manager_id` on published/shared records now ensures that historical ownership and reporting stay intact (including during V1 manager disablement) and makes future transfer workflows straightforward rather than requiring a breaking redesign.

### 2.4 Role-Permission Matrix (V1)

| Capability | `PENDING` | `RECRUIT` | `MANAGER` | `ADMIN` |
|---|:---:|:---:|:---:|:---:|
| View/edit own profile (`name`, `start_date`) | Yes | Yes | Yes | Yes |
| Change own password (requires current password) | Yes | Yes | Yes | Yes |
| Create/edit own Tasks, Issues, Feedback, Notes (delete only while `DRAFT` / `PRIVATE`) | No | Yes | No | No |
| Publish (`DRAFT` → active) / Share Note (one-way) | No | Yes | No | No |
| View own `DRAFT` & `PRIVATE` records | No | Yes | No | No |
| View published/shared records of assigned recruits (`record.manager_id == me`) | No | No | Read-only | Read-only (all) |
| View Dashboard | No | Own data | Assigned recruits' published/shared | All published/shared |
| Generate CSV Reports | No | Own data | Assigned recruit(s) | Any / all recruits |
| List users, assign role, department & manager (with optional open-item transfer) | No | No | No | Yes |
| Disable / re-enable user accounts (with replacement manager handover) | No | No | No | Yes |

> **Privacy Invariant:** `DRAFT` Tasks/Issues/Feedback and `PRIVATE` Additional Notes are strictly private to their author. They **must never** appear in Manager or Admin views, search/filter results, dashboard counts, progress percentages, or CSV reports — they behave as if they do not exist to everyone except the Recruit.

---

## 3. Domain Entities, State Machines & Validation Rules (V1)

### 3.1 Reference / Master Data

#### Department
- Seeded initial list of departments (e.g., `Engineering`, `Product`, `Design`, `Operations`, `People & HR`, `Sales`, `Finance`, `General`) stored in a `departments` master-data table.
- Read-only in V1 (Admin CRUD in V2).

#### Task Category
- Stored in a `task_categories` master-data table with a nullable `department_id` column (`NULL` = global in V1; reserved for per-department categories in V2).
- Seeded V1 global defaults:
  1. `SETUP` — Environment & Tooling Setup
  2. `TRAINING` — Training & Courses
  3. `DOCUMENTATION` — Reading & Documentation
  4. `MEETINGS` — Meetings & Introductions
  5. `PROJECT` — Project / Hands-on Work
  6. `HR_ADMIN` — HR & Administrative
  7. `OTHER` — Other
- Read-only in V1 (Admin CRUD & per-department scoping in V2).

### 3.2 User Account & Profile

| Field | Required | Rules / Constraints |
|---|---|---|
| `email` | Yes | Valid email format, normalized lowercase, unique across all users, max 255 chars. Immutable in V1. |
| `password` | Yes | Minimum 8 characters, at least 1 letter and 1 number; stored hashed (never plaintext). Changing password requires verifying current password. |
| `name` | Yes | Trimmed non-empty string, max 100 chars. |
| `role` | Yes | Enum: `PENDING` (default on signup), `RECRUIT`, `MANAGER`, `ADMIN`. Admin-managed. |
| `department_id` | When active | Required when `role != PENDING`; must reference an active Department. Admin-managed. |
| `manager_id` | No | Only valid when `role == RECRUIT`; if provided, must reference a user with `role == MANAGER` in the **same `department_id`**. Auto-assigned on activation if omitted and a Manager exists in that department. |
| `account_status` | Yes | Enum: `ACTIVE` (default), `DISABLED`. Admin-managed; disabled users cannot authenticate and cannot be assigned new recruits. |
| `start_date` | No | ISO date (`YYYY-MM-DD`). Editable by user on profile or by Admin. |

### 3.3 Task Log

- **Fields:**
  - `owner_id` (required, system-managed; references the Recruit `users.id` who owns the task, set on creation and immutable)
  - `date` (required, ISO date `YYYY-MM-DD`, defaults to today)
  - `title` (required, non-empty, max 150 chars)
  - `description` (optional, max 4,000 chars)
  - `category_id` (required, must reference an active `task_categories` record)
  - `status` (required, enum: `DRAFT`, `TODO`, `IN_PROGRESS`, `COMPLETED`; default `DRAFT`)
  - `priority` (required, enum: `LOW`, `MEDIUM`, `HIGH`; default `MEDIUM`)
  - `department_id` (system-managed; stamped on transition out of `DRAFT`)
  - `manager_id` (system-managed; `NULL` while `DRAFT`, stamped with recruit's current `manager_id` on transition out of `DRAFT`)
- **State Machine & Visibility:**
  - Initial state: `DRAFT` (private to Recruit).
  - Allowed directed transitions:
    - `DRAFT` → `TODO` *(publishes the task and stamps `department_id` & `manager_id`)*
    - `TODO` → `IN_PROGRESS`
    - `IN_PROGRESS` → `COMPLETED`
    - `COMPLETED` → *(terminal / closed — read-only/frozen, no further transitions or edits)*
  - **Forbidden transitions:** Any transition not listed above (e.g., reverting to `DRAFT`, moving backward to `TODO`, or reopening/editing `COMPLETED`) returns HTTP `409 Conflict`. *(Note: the `BLOCKED` task state and Task ↔ Issue linking are deferred to V2 — see Section 8.)*
- **Delete rule:** Recruit can delete their own tasks **only while `status == DRAFT`** (housekeeping before publishing). Deleting a published task is forbidden (HTTP `409 Conflict`).
- **Filters:** `date` (exact or `date_from` / `date_to`), `category_id`, `status` (plus `recruit_id` for Manager/Admin).

### 3.4 Issue Log

- **Fields:**
  - `owner_id` (required, system-managed; references the Recruit `users.id` who owns the issue, set on creation and immutable)
  - `date` (required, ISO date `YYYY-MM-DD`, defaults to today)
  - `title` (required, non-empty, max 150 chars)
  - `description` (required, non-empty, max 4,000 chars)
  - `severity` (required, enum: `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`; default `MEDIUM`)
  - `status` (required, enum: `DRAFT`, `OPEN`, `IN_PROGRESS`, `RESOLVED`; default `DRAFT`)
  - `resolution_notes` (optional while `DRAFT`, `OPEN`, or `IN_PROGRESS`; **required, non-empty, max 4,000 chars when `status == RESOLVED`**)
  - `department_id` / `manager_id` (system-managed; `NULL` while `DRAFT`, stamped on transition out of `DRAFT`)
- **State Machine & Visibility:**
  - Initial state: `DRAFT` (private to Recruit).
  - Allowed directed transitions:
    - `DRAFT` → `OPEN` *(publishes the issue and stamps `department_id` & `manager_id`)*
    - `OPEN` → `IN_PROGRESS`, `RESOLVED` *(moving to `RESOLVED` requires non-empty `resolution_notes`)*
    - `IN_PROGRESS` → `RESOLVED` *(requires non-empty `resolution_notes`)*
    - `RESOLVED` → *(terminal / closed — read-only/frozen, no further transitions or edits)*
  - **Forbidden transitions:** Any transition not listed above (e.g., reverting to `DRAFT`, moving `IN_PROGRESS` → `OPEN`, or reopening/editing `RESOLVED`) returns HTTP `409 Conflict`.
- **Delete rule:** Recruit can delete their own issues **only while `status == DRAFT`** (HTTP `409 Conflict` once published).
- **Filters:** `status`, `severity` (plus `date_from` / `date_to`, and `recruit_id` for Manager/Admin).

### 3.5 Feedback Notes

- **Fields:**
  - `owner_id` (required, system-managed; references the Recruit `users.id` who owns the feedback entry, set on creation and immutable)
  - `date` (required, ISO date `YYYY-MM-DD`, defaults to today)
  - `subject` (required, non-empty, max 150 chars)
  - `type` (required, enum: `POSITIVE`, `SUGGESTION`, `CONCERN`)
  - `details` (required, non-empty, max 4,000 chars)
  - `status` (required, enum: `DRAFT`, `SUBMITTED`, `CLOSED`; default `DRAFT`)
  - `department_id` / `manager_id` (system-managed; `NULL` while `DRAFT`, stamped on transition to `SUBMITTED`)
- **State Machine & Visibility:**
  - Initial state: `DRAFT` (private to Recruit).
  - One-way transitions (Recruit-owned in V1): `DRAFT` → `SUBMITTED` (visible to Manager and Admin; stamps `department_id` & `manager_id`) → `CLOSED` (read-only/frozen; remains visible to Manager/Admin for audit history and stays with a disabled Manager).
  - **Forbidden transitions:** `SUBMITTED` → `DRAFT`, `CLOSED` → `DRAFT`, or `CLOSED` → `SUBMITTED` (HTTP `409 Conflict`).
  - Feedback is always attributed to the submitting Recruit (not anonymous).
- **Edit/Delete rule:** Recruit can edit and delete while `DRAFT`. While `SUBMITTED`, recruit can edit for corrections or mark `CLOSED` (cannot revert to `DRAFT` or delete — `409 Conflict`). Once `CLOSED`, the record is read-only/frozen (no edits or deletes — `409 Conflict`).
- **Filters:** `type`, `status`, `date_from` / `date_to` (plus `recruit_id` for Manager/Admin).

### 3.6 Additional Notes

- **Fields:**
  - `owner_id` (required, system-managed; references the Recruit `users.id` who owns the note, set on creation and immutable)
  - `date` (required, ISO date `YYYY-MM-DD`, defaults to today)
  - `title` (required, non-empty, max 150 chars)
  - `content` (required, non-empty, max 10,000 chars)
  - `tags` (optional list of up to 20 tags; each tag trimmed, non-empty, lowercase, max 30 chars, deduplicated)
  - `status` (required, enum: `PRIVATE`, `SHARED_WITH_MANAGER`, `CLOSED`; default `PRIVATE`)
  - `department_id` / `manager_id` (system-managed; `NULL` while `PRIVATE`, stamped when shared)
- **Lifecycle Transition & UI Control:**
  - Default on creation: `PRIVATE` (visible only to Recruit).
  - One-way transitions (Recruit-owned in V1):
    - `PRIVATE` → `SHARED_WITH_MANAGER` via an explicit **"Share with Manager"** action button with a confirmation dialog explaining the action cannot be undone (not a toggle switch); stamps `department_id` & `manager_id`.
    - `SHARED_WITH_MANAGER` → `CLOSED` via an explicit **"Close Note"** action button with confirmation; renders the note read-only/frozen while keeping it visible to Manager/Admin for audit history (stays anchored to a disabled Manager, whereas open `SHARED_WITH_MANAGER` notes transfer on manager disable).
  - **Forbidden transitions:** `SHARED_WITH_MANAGER` → `PRIVATE`, `PRIVATE` → `CLOSED`, `CLOSED` → `PRIVATE`, or `CLOSED` → `SHARED_WITH_MANAGER` (HTTP `409 Conflict`).
- **Edit/Delete rule:** Recruit can edit while `PRIVATE` or `SHARED_WITH_MANAGER`; delete is allowed **only while `status == PRIVATE`** (`409 Conflict` once shared or closed). Once `CLOSED`, the note is read-only/frozen (no edits or deletes — `409 Conflict`).
- **Filters:** `status` (Recruit sees all; Manager/Admin see `SHARED_WITH_MANAGER` & `CLOSED`), `tag`, `date_from` / `date_to` (plus `recruit_id` for Manager/Admin).

---

## 4. User Stories & Acceptance Criteria (V1)

### Epic 1 — Authentication, Profile & Role Activation

- **US-01 (Sign Up):** As a new user, I can register with my name, email, and password so I can request access to the Onboarding Diary.
  - *AC:* Email uniqueness is enforced; password meets policy; new user is created with `role = PENDING`; user is signed in and routed to their Account page with a clear notice that an Admin must assign their role before other features unlock.
- **US-02 (Sign In & Sign Out):** As a registered user, I can log in with email and password and log out cleanly.
  - *AC:* Invalid credentials return a generic authentication error (no user enumeration); logging out invalidates the session/token.
- **US-03 (Pending-Role Gate):** As a `PENDING` user, I can only access my Account/Profile page until an Admin assigns my role.
  - *AC:* Any navigation or API call to Tasks, Issues, Feedback, Notes, Dashboard, Reports, or Admin endpoints returns `403 Forbidden` (UI redirects to Account page with status banner).
- **US-04 (Profile Management):** As any logged-in user, I can view my email, role, department, and assigned manager (read-only) and update my `name` and `start_date`.
  - *AC:* Attempting to modify `role`, `department_id`, or `manager_id` via profile endpoint is rejected/ignored.
- **US-05 (Change Password):** As any logged-in user, I can change my password from my Account page by providing my current password and a new password.
  - *AC:* Incorrect current password returns `400`/`403`; new password must satisfy password policy and differ from current password.

### Epic 2 — Admin User & Department Assignment

- **US-06 (List & Filter Users):** As an Admin, I can view all users and filter by role (`PENDING`, `RECRUIT`, `MANAGER`, `ADMIN`), account status (`ACTIVE`, `DISABLED`), and department so I can quickly find newly registered users awaiting activation or disabled accounts.
  - *AC:* Pending and disabled users are clearly highlighted; list shows name, email, role, account status, department, assigned manager, and start date.
- **US-07 (Assign Role, Department & Manager):** As an Admin, I can assign a user's role and department, and optionally assign an active same-department Manager for Recruits. When changing a Recruit's manager, I can optionally choose to move their non-closed items to the new manager.
  - *AC:* Assigning a non-`PENDING` role requires a valid `department_id`; assigning a `manager_id` validates that the target user is an `ACTIVE` `MANAGER` in the same `department_id`; if `role == RECRUIT` and `manager_id` is omitted, the system auto-assigns the active same-department Manager with the fewest active recruits (or leaves `NULL` if none exists); when the first active `MANAGER` is added/enabled in a department with unassigned active recruits (`manager_id IS NULL`), those recruits (and their non-closed `manager_id IS NULL` published/shared records) are automatically assigned to that Manager; if `transfer_open_items = true` on a manager change, all non-closed published/shared Tasks, Issues, Feedback, and Notes for that recruit are moved to the new manager while closed/completed records stay with the previous manager.
- **US-08 (Disable & Re-enable User Accounts with Manager Handover):** As an Admin, I can disable or re-enable user accounts, and when disabling a Manager I can pick an active same-department replacement Manager to take over their active recruits and non-closed records.
  - *AC:* Disabled users cannot log in and existing sessions are invalidated; disabling or demoting the sole remaining active Admin returns `409 Conflict`; disabling a Manager who still has active recruits or non-closed published/shared Tasks, Issues, Feedback, or Notes requires a valid active same-department `replacement_manager_id` (otherwise returns `409 Conflict`) and atomically reassigns those active recruits and non-closed records to the replacement Manager while preserving closed/completed records on the disabled Manager.

### Epic 3 — Task Log

- **US-09 (Create Task):** As a Recruit, I can create a task entry (defaulting to `DRAFT`, or created directly as `TODO`) with date, title, description, category, status, and priority.
  - *AC:* If created in `DRAFT`, `manager_id` is `NULL` and invisible to Manager/Admin; if created directly in `TODO`, `department_id` and `manager_id` are stamped immediately.
- **US-10 (Publish & Update Task):** As a Recruit, I can edit my non-completed tasks and advance them along the allowed state machine (`DRAFT` → `TODO` → `IN_PROGRESS` → `COMPLETED`).
  - *AC:* Moving `DRAFT` → `TODO` stamps `department_id` and `manager_id`; any disallowed transition (such as reverting to `DRAFT`, returning to `TODO`, or reopening/editing `COMPLETED`) returns `409 Conflict`.
- **US-11 (Delete Draft Task):** As a Recruit, I can delete my own task entry while it is in `DRAFT` (with confirmation) for data housekeeping.
  - *AC:* Deleting a `DRAFT` task removes it completely; attempting to delete a published task returns `409 Conflict` (and the Delete action is hidden/disabled in the UI).
- **US-12 (Filter & View Tasks):** As a Recruit, I can filter my tasks by date, category, and status; as a Manager, I can view and filter published tasks stamped with my `manager_id`; as an Admin, I can view and filter all published tasks.
  - *AC:* `DRAFT` tasks never appear for Managers or Admins.

### Epic 4 — Issue Log

- **US-13 (Create & Publish Issue):** As a Recruit, I can log an issue or blocker (defaulting to `DRAFT`, or created directly as `OPEN`) with date, title, description, severity, status, and optional resolution notes.
  - *AC:* If created in `DRAFT`, `manager_id` is `NULL`; moving `DRAFT` → `OPEN` (or creating directly as `OPEN`) stamps `department_id` and `manager_id`; cannot revert to `DRAFT`.
- **US-14 (Resolve Issue):** As a Recruit, I can move an `OPEN` or `IN_PROGRESS` issue to `RESOLVED` by providing non-empty `resolution_notes`.
  - *AC:* Submitting `status = RESOLVED` with blank/missing `resolution_notes` returns `400`/`422` validation error; once `RESOLVED`, the issue is terminal/read-only (reopening or editing returns `409 Conflict`).
- **US-15 (Edit & Delete Draft Issue):** As a Recruit, I can edit my non-resolved issues (`DRAFT`, `OPEN`, `IN_PROGRESS`) and delete them only while in `DRAFT`.
  - *AC:* Attempting to delete a published issue or edit a `RESOLVED` issue returns `409 Conflict`.
- **US-16 (Filter & View Issues):** As a Recruit, Manager, or Admin, I can filter issues by `status` and `severity` (scoped to own / assigned published / all published).

### Epic 5 — Feedback Notes

- **US-17 (Draft, Submit & Close Feedback):** As a Recruit, I can draft feedback (`date`, `subject`, `type`, `details`) privately, submit it (`DRAFT` → `SUBMITTED`), and later close it (`SUBMITTED` → `CLOSED`).
  - *AC:* `SUBMITTED` stamps `department_id` and `manager_id` and cannot revert to `DRAFT`; `CLOSED` freezes the record read-only and cannot be reopened.
- **US-18 (Edit & Delete Draft Feedback):** As a Recruit, I can edit my feedback while `DRAFT` or `SUBMITTED`, and delete it only while `DRAFT`.
  - *AC:* Attempting to delete `SUBMITTED`/`CLOSED` feedback or edit `CLOSED` feedback returns `409 Conflict`.
- **US-19 (View Feedback):** As a Manager, I can read `SUBMITTED` and `CLOSED` feedback stamped with my `manager_id`; as an Admin, I can read all `SUBMITTED` and `CLOSED` feedback.

### Epic 6 — Additional Notes

- **US-20 (Create, Edit & Delete Private Notes):** As a Recruit, I can create free-form notes with `date`, `title`, `content`, and `tags` (defaulting to `PRIVATE`), edit them while `PRIVATE` or `SHARED_WITH_MANAGER`, and delete them only while `PRIVATE`.
  - *AC:* Attempting to delete a `SHARED_WITH_MANAGER`/`CLOSED` note or edit a `CLOSED` note returns `409 Conflict`.
- **US-21 (One-Way Share & Close Note):** As a Recruit, I can share a `PRIVATE` note with my Manager via a **Share with Manager** button and confirmation prompt, and later close a shared note via a **Close Note** button with confirmation.
  - *AC:* Sharing sets `status = SHARED_WITH_MANAGER`, stamps `department_id` and `manager_id`, and displays a non-interactive "Shared with Manager" badge (cannot revert to `PRIVATE`); closing sets `status = CLOSED`, freezes the note read-only, and cannot be undone.
- **US-22 (View Shared Notes):** As a Manager or Admin, I can read `SHARED_WITH_MANAGER` and `CLOSED` notes within my scope; `PRIVATE` notes are never returned.

### Epic 7 — Dashboard

- **US-23 (Recruit Dashboard):** As a Recruit, I see summary counts across Tasks, Issues, Feedback, and Notes (with clear distinction for Drafts), task completion progress (`Completed / Total Published`), task counts by priority (`LOW`, `MEDIUM`, `HIGH`), open issues count with breakdown by severity (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`), and recent entries across all 4 categories.
- **US-24 (Manager Dashboard):** As a Manager, I see aggregate summary counts, task completion progress, task counts by priority (`LOW`, `MEDIUM`, `HIGH`), open issues at a glance with breakdown by severity (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`), and recent entries across my assigned recruits' published/shared records, with a recruit filter dropdown.
- **US-25 (Admin Dashboard):** As an Admin, I see organization-wide summary counts, task completion progress, task counts by priority (`LOW`, `MEDIUM`, `HIGH`), open issues with breakdown by severity (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`), recent published/shared entries (filterable by department/recruit), plus a Pending Users count linking to User Management.

### Epic 8 — Reports (CSV in V1; PDF in V2)

- **US-26 (Generate & Download Report):** As a Recruit (own data), Manager (one assigned recruit or all assigned recruits), or Admin (any recruit or all recruits), I can select a **date range** (`date_from` to `date_to`) and **report type** (`TASKS`, `ISSUES`, `FEEDBACK`, or `COMBINED`) and download the generated **CSV** file.
  - *AC:* `date_from <= date_to` is enforced; `COMBINED` includes Tasks, Issues, Feedback, and (optionally via checkbox) Shared Additional Notes.
- **US-27 (Report Privacy & Scoping):** Generated reports strictly enforce role scoping and never include `DRAFT` or `PRIVATE` records in Manager or Admin reports (Recruits' own reports exclude `DRAFT`/`PRIVATE` by default, with an optional toggle to include their own drafts if desired).
- **US-28 (Clean Output Format):** CSV reports use UTF-8 with standard escaping, CSV formula-injection neutralization, and consistent column headers (for `COMBINED` CSV, includes an `entry_type` column). *(PDF format is deferred to V2; CSV satisfies the brief's "Download as PDF or CSV" requirement cleanly for tabular data.)*

---

## 5. UI Flows & Screen Inventory (V1)

1. **Public Auth Screens:**
   - `/login` — Email + password login; link to Sign Up.
   - `/signup` — Name, email, password, confirm password; submits into `PENDING` state and redirects to `/account`.
2. **Account / Profile (`/account`):**
   - Accessible to all authenticated roles (including `PENDING`).
   - Shows pending-activation banner for `PENDING` users; displays read-only role/department/manager; editable name & start date; Change Password form requiring current password.
3. **Dashboard (`/dashboard`):**
   - Summary stat cards (Tasks total/completed % + counts by priority `LOW` / `MEDIUM` / `HIGH`, Open Issues total + counts by severity `LOW` / `MEDIUM` / `HIGH` / `CRITICAL`, Feedback count, Notes count).
   - Recent entries feed across all 4 categories with quick links.
   - Manager/Admin recruit filter selector; Admin pending-users alert card.
4. **Task Log (`/tasks`), Issue Log (`/issues`), Feedback (`/feedback`), Additional Notes (`/notes`):**
   - Consistent list/table view with filter bar, inline **Export CSV** quick-export button (respecting active filters), and "+ New" button (Recruit only).
   - Clear `DRAFT` / `PRIVATE` visual badges for Recruits.
   - One-way confirmation dialogs when publishing out of `DRAFT` (first time), when clicking **Share with Manager** on a Note, and when clicking **Close** on `SUBMITTED` Feedback or a `SHARED_WITH_MANAGER` Note.
   - Manager/Admin see read-only views with a recruit/department filter and no create/edit/delete controls.
5. **Reports (`/reports`):**
   - Form: Report Type (`Tasks`, `Issues`, `Feedback`, `Combined`), Date Range (`From` – `To`), Recruit selector (Manager: All My Recruits or specific recruit; Admin: All or specific recruit; Recruit: self), optional "Include Shared Notes" for Combined, and **Download CSV** button.
6. **Admin User Management (`/admin/users`):**
   - Filterable table of users (filter by role, account status, department; Pending tab for quick triage).
   - Edit modal for `role`, `department`, and (for Recruits) optional `manager` dropdown filtered to **active** Managers in the chosen department, with helper text (*"Leave blank to auto-assign the active manager with the fewest active recruits in this department."*) and, when changing an existing Recruit's manager, an optional checkbox: *"Also move non-closed Tasks, Issues, Feedback, and Shared Notes to the new manager."*
   - **Disable / Re-enable** action per user: when disabling a Manager who has active recruits or non-closed records, displays a handover modal requiring selection of an active same-department replacement Manager (showing counts of active recruits and non-closed items to be moved).

---

## 6. Logical REST API Contract (V1)

All endpoints except `/api/auth/signup` and `/api/auth/login` require authentication. All endpoints except `/api/auth/*` and `/api/account/*` return `403 Forbidden` for `PENDING` users.

### Auth & Account
- `POST /api/auth/signup` — Register new `PENDING` user (`name`, `email`, `password`)
- `POST /api/auth/login` — Authenticate and issue session/token
- `POST /api/auth/logout` — End session
- `GET /api/account/me` — Current user profile, role, department, assigned manager
- `PATCH /api/account/me` — Update own `name`, `start_date`
- `POST /api/account/change-password` — Change password (`current_password`, `new_password`)

### Reference & Scope Lookup Data
- `GET /api/departments` — List active departments
- `GET /api/task-categories` — List active task categories
- `GET /api/recruits?q=&department_id=` (`MANAGER` & `ADMIN` only) — Scoped searchable recruit lookup (by name or email) powering Recruit autocomplete filters across Dashboard, Logs, and Reports (`MANAGER`: returns assigned recruits + any recruit with historical published/shared records stamped to that Manager; `ADMIN`: returns all recruits)

### Admin User Management (`ADMIN` only)
- `GET /api/admin/users?role=&department_id=&account_status=` — List users
- `PATCH /api/admin/users/{id}` — Assign `role`, `department_id`, optional `manager_id` (triggers least-reports auto-assignment among active Managers when `role == RECRUIT` and `manager_id` omitted), and optional `transfer_open_items` (boolean, moves the recruit's non-closed records to the new manager when changing `manager_id`)
- `POST /api/admin/users/{id}/disable` — Disable user account (accepts optional `replacement_manager_id` when disabling a Manager; atomically reassigns active recruits and moves non-closed Tasks/Issues/Feedback/Notes, or returns `409` if blockers remain / last active Admin)
- `POST /api/admin/users/{id}/enable` — Re-enable a disabled user account

### Task Log
- `GET /api/tasks?date=&date_from=&date_to=&category_id=&status=&recruit_id=`
- `POST /api/tasks` (`RECRUIT` only)
- `GET /api/tasks/{id}`
- `PATCH /api/tasks/{id}` (`RECRUIT` owner only; enforces directed Task state machine and rejects edits/transitions on `COMPLETED` with `409`)
- `DELETE /api/tasks/{id}` (`RECRUIT` owner only; `DRAFT` only — returns `409` if published)

### Issue Log
- `GET /api/issues?status=&severity=&date_from=&date_to=&recruit_id=`
- `POST /api/issues` (`RECRUIT` only)
- `GET /api/issues/{id}`
- `PATCH /api/issues/{id}` (`RECRUIT` owner only; enforces directed Issue state machine, requires `resolution_notes` on `RESOLVED`, and rejects edits/transitions on `RESOLVED` with `409`)
- `DELETE /api/issues/{id}` (`RECRUIT` owner only; `DRAFT` only — returns `409` if published)

### Feedback Notes
- `GET /api/feedback?type=&status=&date_from=&date_to=&recruit_id=`
- `POST /api/feedback` (`RECRUIT` only)
- `GET /api/feedback/{id}`
- `PATCH /api/feedback/{id}` (`RECRUIT` owner only; rejects `SUBMITTED`/`CLOSED` → `DRAFT` and edits on `CLOSED` with `409`)
- `POST /api/feedback/{id}/close` (`RECRUIT` owner only; one-way `SUBMITTED` → `CLOSED`)
- `DELETE /api/feedback/{id}` (`RECRUIT` owner only; `DRAFT` only — returns `409` if `SUBMITTED` or `CLOSED`)

### Additional Notes
- `GET /api/notes?status=&tag=&date_from=&date_to=&recruit_id=`
- `POST /api/notes` (`RECRUIT` only; created as `PRIVATE`)
- `GET /api/notes/{id}`
- `PATCH /api/notes/{id}` (`RECRUIT` owner only; does not change `status`; rejects edits on `CLOSED` with `409`)
- `POST /api/notes/{id}/share` (`RECRUIT` owner only; one-way `PRIVATE` → `SHARED_WITH_MANAGER`, stamps `department_id` & `manager_id`)
- `POST /api/notes/{id}/close` (`RECRUIT` owner only; one-way `SHARED_WITH_MANAGER` → `CLOSED`)
- `DELETE /api/notes/{id}` (`RECRUIT` owner only; `PRIVATE` only — returns `409` if `SHARED_WITH_MANAGER` or `CLOSED`)

### Dashboard & Reports
- `GET /api/dashboard?recruit_id=&department_id=` — Role-scoped summary counts, task completion progress, task counts by priority (`LOW`/`MEDIUM`/`HIGH`), open issues count & breakdown by severity (`LOW`/`MEDIUM`/`HIGH`/`CRITICAL`), recent entries across all 4 categories
- `GET /api/reports/export?type=TASKS|ISSUES|FEEDBACK|COMBINED&format=CSV&date_from=&date_to=&recruit_id=&include_notes=` — Streams downloadable CSV with proper `Content-Type` and `Content-Disposition` headers (`format` defaults to `CSV`; `PDF` pluggable in V2)

### Standard Error Contract
- Consistent JSON envelope: `{ "error": { "code": "...", "message": "...", "details": [...] } }`
- Status codes: `400`/`422` validation failure, `401` unauthenticated, `403` forbidden (role/scope violation or disabled account), `404` resource not found (or private to another user), `409` state conflict (e.g., reverting to `DRAFT`/`PRIVATE`, editing/reopening `CLOSED`, deleting a published/shared record, disabling a Manager with unresolved active recruits or non-closed records, demoting/disabling last active Admin, duplicate email).

---

## 7. Non-Functional Requirements (V1)

- **Responsive Web UI:** Usable on desktop, tablet, and mobile viewports.
- **Persistence:** All data persisted in a relational database with schema migrations and referential integrity.
- **Security:** Passwords hashed with a strong slow hash (e.g., bcrypt/Argon2); server-side authorization and privacy filtering enforced on every endpoint; CSRF/XSS/SQLi protections; CSV formula-injection neutralization on exports.
- **Testability & Clean Separation:** Seed script for initial Admin, departments, and task categories; deterministic behavior for auto-assignment and report generation.

---

## 8. V2 Roadmap & Step 3 Extension Backlog

The PDF brief requires building **at least two extensions** in Step 3 once the V1 core app is working. The agreed backlog below is grouped by theme so we can select our Step 3 extensions cleanly after V1:

### A. Security, Identity & Admin Governance
1. **Self-Signup Toggle & Admin User Creation:** Admins can disable open self-signup and create user accounts directly.
2. **Allowed Signup Email Domain(s):** Admin setting to restrict self-signup to a configured allowlist of corporate email domains (e.g., `@company.com`); unrestricted when empty.
3. **Optional Email Verification:** Admin toggle to require email verification on self-signup, backed by configurable SMTP settings.
4. **TOTP Two-Factor Authentication (2FA):** Optional by default, configurable as mandatory by Admin; users can enroll/unenroll multiple authenticator devices (at least one required if mandatory) with recovery codes; Admins can unenroll users; changing password or unenrolling requires TOTP or recovery code verification.

### B. Master-Data Evolution
5. **Admin-Managed Departments & Per-Department Task Categories:** Admin CRUD for departments and task categories (including soft-deactivation and department-scoped categories while preserving historical task categories).

### C. Work Management & Collaboration
6. **Many-to-Many Task ↔ Issue Connection & `BLOCKED` Task State:**
   - Many-to-many link between Tasks and Issues (allowing both task-specific blockers and standalone general issues).
   - Connecting an open (`OPEN` / `IN_PROGRESS`) issue to a `TODO` or `IN_PROGRESS` task automatically moves the task to `BLOCKED`; manually moving a task to `BLOCKED` requires connecting an existing open issue or creating a new connected `OPEN` issue.
   - A task must remain `BLOCKED` while any connected open issue exists; when all connected open issues are `RESOLVED` or disconnected, the task automatically unblocks to `IN_PROGRESS` (and `BLOCKED` → `COMPLETED` is also supported once unblocked).
   - Task Details displays a list of connected issues (title + state); Issue Details displays a list of connected tasks (title + state).
7. **Comments & Manager-Driven Close Workflows:** Threaded discussion between Recruit and Manager on published tasks/issues, plus Manager acknowledgement/close workflows for Feedback and Shared Notes.
8. **Activity / Audit History Log:** Timestamped change history on Tasks, Issues, and Notes.
9. **Manager-Assigned Tasks:** Managers can create and assign onboarding tasks directly to their recruits.
10. **Task Due Dates & Time Reporting:** Optional due dates and effort/time logging per task.
11. **Task Hierarchies:** Super-tasks / onboarding projects with nested sub-tasks.
12. **Kanban / Jira-Style Task Board:** Drag-and-drop status board for Recruits (read-only board view for Managers).

### D. Discovery, Analytics & Additional Reports
13. **Additional Management Reports (CSV; PDF only if layout requires it):**
    - *(No PDF reports until a specific report requires formatting/layout that CSV cannot support)*
    - *Recruit Progress Summary* (per-recruit completion %, category/priority breakdown, issue & feedback metrics)
    - *Team / Manager Rollup* (one-row-per-recruit comparison across a manager's team)
    - *Open Blockers & High-Severity Issues* (actionable risk report across assigned recruits)
    - *Feedback Themes Summary* (aggregated `Positive` / `Suggestion` / `Concern` breakdown across cohorts)
14. **Global Search, Multi-Tag Filtering & Dashboard Tag Cloud:** Cross-entity keyword search, multi-tag filtering, and an interactive tag cloud on the Dashboard (sized by usage frequency, clicking a tag jumps straight to matching notes within the user's scope).
15. **Onboarding Checklists:** Reusable department onboarding checklist templates with progress tracking.
16. **Dashboard Analytics Charts:** Visual trend charts (completion velocity, issue resolution trends, category distribution).

---

## 9. V3 / Future Provisions (Out of Scope for V1 & V2)

These organizational workflows are intentionally **not** in V1 or V2 scope, but V1's data model (record-level `department_id` & `manager_id` stamping on publish/share, and `task_categories.department_id`) is explicitly designed to support them cleanly when needed:

- **Recruit Department Transfers:** Moving a recruit to a new department while keeping historical published/shared records anchored to their original department and manager.
- **Per-Record "Transfer to New Manager":** Selective Admin action to transfer an individual published/shared record to a recruit's new manager when relevant.
- **Manager Department Moves / Role-Change Handover:** Moving an active manager across departments or changing their role with structured handover *(note: Manager **disablement** handover is already covered in V1)*.

---

## 10. Traceability: Additions, Variations & Extensions Beyond the Original PDF Brief

To keep V1 reviewable against [`doc/reference/Onboarding_Diary_App_Requirements.pdf`](./reference/Onboarding_Diary_App_Requirements.pdf), every capability that refines or extends the original 2-page brief is explicitly cataloged below with its rationale.

### 10.1 V1 Operational Additions & Refinements (Included in V1 to Prevent Data-Flow Dead Ends & Security Gaps)

| # | Addition / Refinement | PDF Baseline | Why Added in V1 |
|---|---|---|---|
| 1 | **`PENDING` role gate on self-signup** | Sign up with email/password + 3 roles (`Recruit`, `Manager`, `Admin`) | Allows Managers and Admins to self-register and be promoted by an Admin without needing a separate Admin user-creation form in V1, while blocking unapproved accounts from accessing app data. |
| 2 | **Seeded initial Admin & Last-Admin lockout guard** | Admin manages users | Prevents bootstrap dead end (first Admin) and accidental total admin lockout (cannot demote or disable the last active Admin). |
| 3 | **Change Password (requiring current password)** | Auth with email/password | Essential basic account hygiene so users (including seeded Admin) can rotate passwords safely. |
| 4 | **Account Disablement (`ACTIVE` / `DISABLED`) & Manager Handover Invariant** | Admin manages users | Prevents dead ends when a Manager leaves/becomes inactive: disabled users cannot log in, disabled Managers cannot receive recruits, and disabling a Manager atomically hands over active recruits and non-closed items to an active replacement Manager while preserving closed history. |
| 5 | **Same-Department Manager Scoping + Least-Reports Auto-Assignment + First-Manager Auto-Claim** | Managers view recruits they oversee | Defines concrete, deterministic scoping (multiple managers per department, same-department rule), keeps Admin manager selection optional via balanced auto-assignment, and automatically assigns unassigned (`manager_id = NULL`) active recruits (and their non-closed `NULL`-manager items) when the first active Manager joins a department. |
| 6 | **Optional Open-Item Transfer on Manager Reassignment (`transfer_open_items`)** | Admin manages users | Avoids orphaned in-progress work when an Admin reassigns a Recruit to another Manager while keeping closed/completed history intact. |
| 7 | **`DRAFT` / `PRIVATE` initial state & one-way publish/share** | CRUD on Tasks, Issues, Feedback, Notes | Gives recruits private workspace to draft entries before managers see them, while preventing recruits from pulling published items back to manipulate management reports. |
| 8 | **Delete restricted to `DRAFT` / `PRIVATE` only** | Task Log lists create/edit/delete | Preserves housekeeping deletion before publish while preventing post-publish tampering with manager views and reports. |
| 9 | **Recruit-owned `CLOSED` state on Feedback & Shared Notes** | Feedback has no status; Notes have no lifecycle | Gives every entity a clear closed/terminal state so the Manager-disable handover rule cleanly distinguishes open work (transfers) from completed/closed history (stays anchored). |
| 10 | **`resolution_notes` required on `RESOLVED` Issues** | Issue Log includes `resolution notes` field | Prevents closing issues without documenting how they were resolved. |
| 11 | **Seeded master data (`departments`, `task_categories` with nullable `department_id`)** | Task Log includes `category`; Profile includes `department` | Ensures consistent filtering/reporting in V1 and makes V2 Admin CRUD & per-department categories non-breaking. |
| 12 | **Record-level `department_id` & `manager_id` stamping on publish/share** | Not specified in PDF | Preserves accurate historical ownership during V1 manager disablement/reassignment and establishes a non-breaking data-model provision for V3 org transfers. |
| 13 | **Recruit self-export on CSV Reports** | PDF specifies Reports + *"Managers can generate reports for recruits they oversee"* | Lets recruits export their own onboarding diary while keeping Managers scoped to assigned recruits and Admins scoped to all non-private data. |

### 10.2 V2 Extensions & V3 Future Provisions (Explicitly Deferred Beyond V1)

- **V2 / Step 3 Extensions (Section 8):** Admin self-signup toggle + Admin user creation, allowed signup email domain(s) allowlist, optional SMTP email verification, TOTP 2FA (multi-device + recovery codes), Admin-managed Departments & per-department Task Categories, Many-to-many Task ↔ Issue linking & `BLOCKED` task state, Comments & Manager-driven close workflows, Activity/Audit History log, Manager-assigned tasks, Due dates & time reporting, Task hierarchies, Kanban/Jira-style board, 4 additional management reports (*Recruit Progress Summary*, *Team/Manager Rollup*, *Open Blockers & High-Severity Issues*, *Feedback Themes Summary*), Global search, multi-tag filtering & Dashboard tag cloud, Onboarding checklists, and Dashboard analytics charts.
- **V3 / Future Provisions (Section 9):** Voluntary cross-department Recruit transfers, per-record *"Transfer to New Manager"* action, and active Manager department/role-change handover.
