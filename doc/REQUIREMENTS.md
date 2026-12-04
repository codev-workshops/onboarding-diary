# Onboarding Diary Application — Detailed Requirements Specification

**Status:** Approved (Finalized for Architecture & UX)  
**Source Brief:** [`doc/reference/Onboarding_Diary_App_Requirements.pdf`](./reference/Onboarding_Diary_App_Requirements.pdf)  
**Scope Precedence:** Where any elaboration conflicts with the original PDF brief, **the PDF brief takes precedence**. V1 stays tightly aligned to the PDF brief, adding only essential operational controls (such as draft privacy, password change, and safe role activation). Broader enhancements are captured in the **V2 / Step 3 Extension Backlog**.  
**V2 Refinement:** Section 11 holds the approved V2 specifications.  
**V3 Refinement:** Section 12 holds the approved V3 specifications (not yet scheduled for development). Everything else not refined and approved is **not in scope** (Section 9).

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
- **Record-Level Department & Manager Stamping (Future Design Provision):**
  - While a Task, Issue, or Feedback is in `DRAFT`, or an Additional Note is `PRIVATE`, its `manager_id` is `NULL` (and it is completely invisible outside the recruit).
  - The moment a Task, Issue, or Feedback leaves `DRAFT`, or an Additional Note transitions to `SHARED_WITH_MANAGER`, the system stamps the recruit's current `department_id` and `manager_id` onto that record.
  - **Design justification:** In any real organization, recruits and managers eventually move across departments or teams. Although voluntary cross-department transfers and manager moves are **not in scope (possible future, Section 9)**, stamping `department_id` and `manager_id` on published/shared records now ensures that historical ownership and reporting stay intact (including during V1 manager disablement) and makes future transfer workflows straightforward rather than requiring a breaking redesign.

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

### Epic 8 — Reports (CSV in V1; PDF deferred to V3)

- **US-26 (Generate & Download Report):** As a Recruit (own data), Manager (one assigned recruit or all assigned recruits), or Admin (any recruit or all recruits), I can select a **date range** (`date_from` to `date_to`) and **report type** (`TASKS`, `ISSUES`, `FEEDBACK`, or `COMBINED`) and download the generated **CSV** file.
  - *AC:* `date_from <= date_to` is enforced; `COMBINED` includes Tasks, Issues, Feedback, and (optionally via checkbox) Shared Additional Notes.
- **US-27 (Report Privacy & Scoping):** Generated reports strictly enforce role scoping and never include `DRAFT` or `PRIVATE` records in Manager or Admin reports (Recruits' own reports exclude `DRAFT`/`PRIVATE` by default, with an optional toggle to include their own drafts if desired).
- **US-28 (Clean Output Format):** CSV reports use UTF-8 with standard escaping, CSV formula-injection neutralization, and consistent column headers (for `COMBINED` CSV, includes an `entry_type` column). *(PDF format is deferred to V3; CSV satisfies the brief's "Download as PDF or CSV" requirement cleanly for tabular data.)*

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
- `GET /api/reports/export?type=TASKS|ISSUES|FEEDBACK|COMBINED&format=CSV&date_from=&date_to=&recruit_id=&include_notes=` — Streams downloadable CSV with proper `Content-Type` and `Content-Disposition` headers (`format` defaults to `CSV`; `PDF` pluggable in V3)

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
1. ~~**Self-Signup Toggle & Admin User Creation:** Admins can disable open self-signup and create user accounts directly.~~ *(Dropped — not planned.)*
2. **Allowed Signup Email Domain(s):** Configuration setting to restrict self-signup to an allowlist of email domains (e.g., `company.com`); unrestricted when empty. *(Refined in Section 11.2.)*
3. **Optional Email Verification:** Configuration setting to require email verification on self-signup, backed by configurable SMTP settings, with SMTP connectivity monitoring and Admin notifications. *(Refined in Sections 11.7 – 11.8.)*
4. **TOTP Two-Factor Authentication (2FA):** Per-role configuration policy (`NOT_AVAILABLE` / `OPTIONAL` / `MANDATORY` for Admins, Managers, and Recruits); one authenticator device per user with recovery codes; enrolled users verify TOTP at login, password change, device change, and unenroll; unenroll only when optional; Admins can reset another user's enrollment. *(Refined in Section 11.3.)*

### B. Master-Data Evolution
5. **Admin-Managed Departments & Per-Department Task Categories:** Admin CRUD for departments and task categories (including soft-deactivation and department-scoped categories while preserving historical task categories). *(Refined in Section 11.19.)*

### C. Work Management & Collaboration *(Refined in Section 11.20)*
6. **Many-to-Many Task ↔ Issue Connection & `BLOCKED` Task State:**
   - Many-to-many link between Tasks and Issues (allowing both task-specific blockers and standalone general issues).
   - Connecting an open (`OPEN` / `IN_PROGRESS`) issue to a `TODO` or `IN_PROGRESS` task automatically moves the task to `BLOCKED`; manually moving a task to `BLOCKED` requires connecting an existing open issue or creating a new connected `OPEN` issue.
   - A task must remain `BLOCKED` while any connected open issue exists; when all connected open issues are `RESOLVED` or disconnected, the task automatically unblocks to `IN_PROGRESS`, from where it can be completed (`BLOCKED` → `COMPLETED` directly is not allowed).
   - Task Details displays a list of connected issues (title + state); Issue Details displays a list of connected tasks (title + state).
7. **Comments & Manager-Driven Close Workflows:** Threaded discussion between Recruit and Manager on published tasks/issues, plus Manager acknowledgement/close workflows for Feedback and Shared Notes.
8. **Activity / Audit History Log:** Timestamped change history on Tasks, Issues, and Notes.
9. **Manager-Assigned Tasks:** Managers can create and assign onboarding tasks directly to their recruits.
10. **Task Due Dates & Time Reporting:** Optional due dates and effort/time logging per task.
11. ~~**Task Hierarchies:** Super-tasks / onboarding projects with nested sub-tasks.~~ *(Removed from V2 — Section 11.20.)*
12. **Kanban / Jira-Style Task Board:** Drag-and-drop status board for Recruits (read-only board view for Managers).

### D. Discovery, Analytics & Additional Reports *(V3 — refined and approved in Section 12; the priority/severity pie charts were delivered in V2, Section 11.18)*
13. **Additional Management Reports (CSV; PDF only if layout requires it):** *(Refined for V3 in Section 12.4.)*
    - *(No PDF reports until a specific report requires formatting/layout that CSV cannot support)*
    - *Recruit Progress Summary* (per-recruit completion %, category/priority breakdown, issue & feedback metrics)
    - *Team / Manager Rollup* (one-row-per-recruit comparison across a manager's team)
    - *Open Blockers & High-Severity Issues* (actionable risk report across assigned recruits)
    - *Feedback Themes Summary* (aggregated `Positive` / `Suggestion` / `Concern` breakdown across cohorts)
14. **Global Search, Multi-Tag Filtering & Dashboard Tag Cloud:** Cross-entity keyword search, multi-tag filtering, and an interactive tag cloud on the Dashboard (sized by usage frequency, clicking a tag jumps straight to matching notes within the user's scope). *(Refined for V3 in Section 12.2.)*
15. **Onboarding Checklists:** Reusable department onboarding checklist templates with progress tracking. *(Refined for V3 in Section 12.1.)*
16. **Dashboard Analytics Charts:** Visual trend charts (completion velocity, issue resolution trends, category distribution). *(Priority/severity pie charts refined in Section 11.18; trend charts refined for V3 in Section 12.3.)*

---

## 9. V3 Scope & Not-in-Scope (Possible Future) Items

**V3 scope (moved from Section 8.D; approved in Section 12, not yet scheduled for development):** additional management reports (Recruit Progress Summary, Team / Manager Rollup, Open Blockers & High-Severity Issues, Feedback Themes Summary), PDF report output (only where CSV cannot meet a layout need, ADR-07; both refined in Section 12.4), global search / multi-tag filtering / Dashboard tag cloud (refined in Section 12.2), onboarding checklists (refined in Section 12.1), and dashboard trend charts (completion velocity, issue resolution trends, category distribution; refined in Section 12.3).

**Not in scope for now (possible future):**

These organizational workflows are not refined or approved and are **not in scope** for V1, V2, or V3. They may be considered in the future; V1's data model (record-level `department_id` & `manager_id` stamping on publish/share, and `task_categories.department_id`) is explicitly designed to support them cleanly when needed:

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

### 10.2 V2 Extensions, V3 Scope & Not-in-Scope Items

- **V2 / Step 3 Extensions (Section 8, refined in Section 11):** allowed signup email domain(s), configurable SMTP email verification with Admin notifications, password reset by email & Admin-set temporary passwords, TOTP 2FA (per-role policy, single device + recovery codes), Admin User Account Detail, Admin-managed Departments & per-department Task Categories, Task creator/assignee, many-to-many Task ↔ Issue linking & `BLOCKED` task state, Comments & Manager-driven close workflows, Activity/Audit History log, Manager-assigned tasks, Due dates & time reporting, Kanban board, and Dashboard priority/severity pie charts.
- **V3 (approved, Section 12):** Onboarding checklists (12.1), global search / multi-tag filtering / tag cloud (12.2), dashboard analytics charts (12.3), and additional management reports with the Recruit Progress Summary PDF (12.4).
- **Dropped:** Self-signup toggle & Admin user creation (A.1) and task hierarchies (C.11).
- **Not in scope for now (possible future, Section 9):** Voluntary cross-department Recruit transfers, per-record *"Transfer to New Manager"* action, and active Manager department/role-change handover.

---

## 11. V2 Refined Specifications (Step 3 Extensions)

**Status:** Approved for V2 development (`doc/PROJECT_PLAN.md` Part B). Items below refine Section 8 backlog entries and supersede their earlier wording where they differ.

**Configuration over Admin UI:** The Onboarding Diary is a single-tenant deployment, so V2 security policies are **deployment configuration** (Spring properties / environment variables), not Admin settings screens. Values are read at startup; changing them requires an application restart. Invalid values fail startup with a clear message (fail-fast).

### 11.1 Configuration Summary

| Property | Environment Variable | Allowed Values | Default | Effect |
|---|---|---|---|---|
| `app.security.signup.allowed-email-domains` | `APP_SECURITY_SIGNUP_ALLOWED_EMAIL_DOMAINS` | Comma-separated domain list (no wildcards) | *(empty)* | Restricts self-signup email domains; empty allows any domain (Section 11.2). |
| `app.security.totp.policy.admin` | `APP_SECURITY_TOTP_POLICY_ADMIN` | `NOT_AVAILABLE` \| `OPTIONAL` \| `MANDATORY` | `OPTIONAL` | TOTP policy for `ADMIN` users (Section 11.3). |
| `app.security.totp.policy.manager` | `APP_SECURITY_TOTP_POLICY_MANAGER` | `NOT_AVAILABLE` \| `OPTIONAL` \| `MANDATORY` | `OPTIONAL` | TOTP policy for `MANAGER` users. |
| `app.security.totp.policy.recruit` | `APP_SECURITY_TOTP_POLICY_RECRUIT` | `NOT_AVAILABLE` \| `OPTIONAL` \| `MANDATORY` | `OPTIONAL` | TOTP policy for `RECRUIT` users. |
| `app.security.totp.issuer` | `APP_SECURITY_TOTP_ISSUER` | Non-blank text | `Onboarding-Diary` | Title of the entry added to the user's authenticator app. |
| `app.security.totp.encryption-key` | `APP_SECURITY_TOTP_ENCRYPTION_KEY` | Base64-encoded 256-bit key | Local-only default in `dev`/`test` | Encrypts TOTP secrets at rest; **required** in `postgres`/`mariadb` profiles. |
| `app.security.totp.reset-email` | `APP_SECURITY_TOTP_RESET_EMAIL` | Email address | *(empty)* | Operations emergency reset of one user's TOTP at startup (Section 11.3.6). |
| `app.security.email-verification.enabled` | `APP_SECURITY_EMAIL_VERIFICATION_ENABLED` | `true` \| `false` | `false` | Requires email verification on self-signup (Section 11.7). |
| `app.public-base-url` | `APP_PUBLIC_BASE_URL` | Absolute URL | *(empty)* | Frontend base URL used in verification and password-reset links; required when SMTP is configured. |
| `app.mail.host` | `APP_MAIL_HOST` | Hostname | *(empty)* | SMTP server host. **Setting it configures SMTP**, which enables password reset (Section 11.12) and connectivity checks; required when verification is enabled. |
| `app.mail.port` | `APP_MAIL_PORT` | Port number | `465` (`SSL`), `587` (`STARTTLS`), `25` (`NONE`) | SMTP server port. |
| `app.mail.security` | `APP_MAIL_SECURITY` | `NONE` \| `SSL` \| `STARTTLS` | `STARTTLS` | SMTP transport security. |
| `app.mail.username` | `APP_MAIL_USERNAME` | Text | *(empty)* | SMTP user; required when SMTP is configured. |
| `app.mail.password` | `APP_MAIL_PASSWORD` | Secret | *(empty)* | SMTP password; required when SMTP is configured. |
| `app.mail.from-address` | `APP_MAIL_FROM_ADDRESS` | Email address | *(empty)* | Sender address; required when SMTP is configured. |
| `app.mail.from-name` | `APP_MAIL_FROM_NAME` | Text | `Onboarding Diary` | Sender display name. |
| `app.mail.health-check-interval` | `APP_MAIL_HEALTH_CHECK_INTERVAL` | ISO-8601 duration | `PT15M` | SMTP connectivity check interval (Section 11.7.5). |
| `app.cleanup.interval` | `APP_CLEANUP_INTERVAL` | ISO-8601 duration | `PT15M` | Interval of the single cleanup job that removes expired unverified accounts, login challenges, password reset rows, and unfinished TOTP setups. |
| `app.business-time-zone` | `APP_BUSINESS_TIME_ZONE` | IANA zone ID | `UTC` | Defines "today" for date-only rules such as overdue tasks and daily email limits (`doc/ARCHITECTURE.md` ADR-26). |

### 11.2 Allowed Signup Email Domains (Refines Backlog A.2)

- **Default:** Empty list — self-signup accepts any email domain (V1 behavior).
- **Format:** Comma-separated list of plain domains, e.g. `company.com,company.co.uk`. Entries are trimmed and lowercased; empty entries are ignored. **No wildcards:** entries containing `*`, `@`, or whitespace fail startup validation.
- **Matching:** Exact, case-insensitive match of the email's domain part (text after `@`) against the list. Subdomains are **not** implied — `team.company.com` must be listed explicitly to be allowed.
- **Scope — signup only:** Validated only on `POST /api/auth/signup`. Login, profile updates, Admin role/department changes, and the bootstrap Admin are not checked. Enabling or changing the list **never affects existing accounts**.
- **Ordering:** The domain check runs before the duplicate-email check, so a rejected domain never reveals whether an account exists.
- **Error:** `400 EMAIL_DOMAIN_NOT_ALLOWED` with a human-readable message listing the allowed domains (e.g. *"Sign-up is limited to these email domains: company.com, company.co.uk."*), shown inline on the Sign Up email field.

### 11.3 TOTP Two-Factor Authentication (Refines Backlog A.4)

#### 11.3.1 Policy Model

Each active role has its own configured policy (Section 11.1). A user's **effective policy** is determined by their current role:

| User Role | Effective TOTP Policy |
|---|---|
| `ADMIN` / `MANAGER` / `RECRUIT` | The configured policy for that role. |
| `PENDING` | `OPTIONAL` if **all three** role policies are `OPTIONAL`; `MANDATORY` if **all three** are `MANDATORY`; otherwise `NOT_AVAILABLE` (enrollment becomes available after role assignment). |

| Policy | Behavior |
|---|---|
| `NOT_AVAILABLE` | Feature is hidden. Login is password-only and no TOTP step-up is requested. Any existing enrollment is kept **dormant** and ignored; it becomes active again if the policy is later set to `OPTIONAL` or `MANDATORY`. |
| `OPTIONAL` | The user may enroll from the Account page (button → scan QR code → confirm code). An enrolled user may unenroll (TOTP or recovery code required). |
| `MANDATORY` | A user without an enrollment is forced to enroll before receiving a session — at **signup** (when the `PENDING` effective policy is `MANDATORY`) or at their **next login**. An enrolled user **cannot unenroll**; they can only change to a new device. |

- **Enforcement point:** Mandatory enrollment is enforced at signup and login. Role assignment or configuration changes do not end existing sessions; the new effective policy is enforced at the user's next login. The Account page always reflects the current effective policy (e.g., once an Admin assigns a role whose policy is `OPTIONAL`, the **Enable two-factor authentication** button appears immediately).

#### 11.3.2 Enrollment & Device Change (Single Authenticator per User)

- Each user has **at most one** enrolled authenticator device.
- **Algorithm:** RFC 6238 TOTP (SHA-1, 6 digits, 30-second period), accepting ±1 time step for clock drift — compatible with Google Authenticator, Microsoft Authenticator, Authy, 1Password, etc.
- **Enrollment:** The user scans a QR code (or types the manual setup key) labeled `{issuer}:{email}`, where `issuer` is `app.security.totp.issuer`. Enrollment completes only after the user enters a valid code from the new device; **10 recovery codes** are then shown once.
- **Change device:** From the Account page the user verifies with the current device code (or a recovery code), scans a new QR code, and confirms with a code from the new device. The new device replaces the old one atomically; the old device stops working immediately. Existing recovery codes remain valid.
- **Unenroll:** Allowed **only** when the effective policy is `OPTIONAL`, and requires a TOTP or recovery code. Removes the device and all recovery codes.
- **Unfinished setup:** A pending enrollment/device-change setup that is not confirmed within 10 minutes expires and must be restarted.

#### 11.3.3 Recovery Codes

- 10 single-use codes generated at enrollment, shown **once** with Copy and Download (`.txt`) actions, and stored only as hashes.
- A recovery code is accepted anywhere a TOTP code is accepted (Section 11.3.4).
- The Account page shows the number of unused codes. **Regenerate recovery codes** (requires TOTP or recovery code) replaces all previous codes.
- After signing in with a recovery code, the UI shows the remaining count and suggests changing device or regenerating codes.
- If the device and all recovery codes are lost, an Admin resets the user's enrollment (Section 11.3.5).

#### 11.3.4 Verification Required When Enrolled

When the user is enrolled and their effective policy is not `NOT_AVAILABLE`, a TOTP code (or recovery code) is required for:
1. **Login** (second step after a correct password).
2. **Change password** (in addition to the current password).
3. **Change device**, **Regenerate recovery codes**, and **Unenroll**.
4. **Admin re-authentication** before resetting another user's TOTP (Section 11.3.5).

Revoking own sessions (*Sign out all sessions*) and logout do not require TOTP.

#### 11.3.5 Admin Intervention

- **Manage Users** shows a **2FA** column (`Enrolled` / `Not enrolled`) and a **Reset 2FA** action for users who have an enrollment.
- **Re-authentication:** Before resetting another user's TOTP, the Admin must re-authenticate in the confirmation dialog with their own TOTP or recovery code if the Admin is enrolled (and their effective policy is not `NOT_AVAILABLE`), otherwise with their own password.
- **Effect:** Removes the target's device and recovery codes and revokes all of the target's sessions. If the target's effective policy is `MANDATORY`, they are forced to enroll again at their next login.
- **Own account:** Admins cannot use Reset 2FA on themselves. Like any user, an Admin can unenroll from their own Account page when their effective policy is `OPTIONAL`.

#### 11.3.6 Operations Emergency Reset

- If an Admin cannot sign in (e.g., the only Admin lost both device and recovery codes), operations sets `APP_SECURITY_TOTP_RESET_EMAIL=<email>` and restarts the application.
- At startup the matching user's enrollment and recovery codes are removed and their sessions revoked, and a `WARN` log entry records the reset. The step is idempotent; operations should remove the variable afterwards.

#### 11.3.7 Brute-Force, Replay & Session Rules

- **Login challenge:** A correct password returns a short-lived, single-use challenge instead of a session. The challenge is valid for **5 minutes** and is invalidated after **5 wrong codes**; the user must then sign in again with their password.
- **No code reuse:** A TOTP code that was already accepted cannot be used again within its time window, and an earlier time step is never accepted after a later one.
- **Step-up failures:** After 5 consecutive wrong codes on authenticated actions (Section 11.3.4 items 2–4), all of the user's sessions are revoked. A successful verification resets the counter.
- **Generic errors:** Wrong or expired codes return a generic message (*"The verification code is invalid or has expired."*).
- **Session revocation:** Enrollment, device change, unenroll, and Admin reset revoke the user's other sessions; the acting user receives a fresh session (same pattern as Change Password).

#### 11.3.8 UI Flows

1. **Login (`/login`):** Email + password. If TOTP is required, a **Verification code** step follows, with a **Use a recovery code** option. If enrollment is mandatory and missing, the user is taken to **Set up two-factor authentication**.
2. **Forced enrollment (`/login/enroll`):** QR code + manual setup key → enter code → recovery codes (acknowledge saved) → continue to the user's landing page. No other navigation is available; **Cancel** returns to `/login`.
3. **Sign Up (`/signup`):** When the `PENDING` effective policy is `MANDATORY`, a successful signup continues directly into forced enrollment before the Account page.
4. **Account (`/account`) — Two-factor authentication card** (hidden when the effective policy is `NOT_AVAILABLE`):
   - *Not enrolled (`OPTIONAL`):* status text and **Enable two-factor authentication** button.
   - *Enrolled:* enrolled date, unused recovery-code count, **Change device**, **Regenerate recovery codes**, and **Disable two-factor authentication** (`OPTIONAL` only; under `MANDATORY` a note explains it is required by your organization).
   - **Change Password** form shows a verification-code field when the user is enrolled.
5. **Manage Users (`/admin/users`):** **2FA** column and **Reset 2FA** confirmation dialog with the Admin re-authentication field.

### 11.4 User Stories & Acceptance Criteria (V2 — Identity Hardening)

- **US-29 (Allowed Signup Email Domains):** As an operator, I can restrict self-signup to configured email domains so only organization emails can register.
  - *AC:* Empty list allows any domain; listed domains match exactly and case-insensitively (no wildcards, no implied subdomains); a non-matching email returns `400 EMAIL_DOMAIN_NOT_ALLOWED` before any duplicate-email check; existing accounts, login, and Admin actions are unaffected; invalid entries fail startup.
- **US-30 (Per-Role TOTP Policy Configuration):** As an operator, I can set the TOTP policy for Admins, Managers, and Recruits (`NOT_AVAILABLE`, `OPTIONAL`, `MANDATORY`) and the authenticator issuer title through configuration.
  - *AC:* Defaults are `OPTIONAL` for all roles and issuer `Onboarding-Diary`; `PENDING` effective policy follows Section 11.3.1; invalid values fail startup; changes are enforced at each user's next login.
- **US-31 (Optional Self-Enrollment):** As a user whose effective policy is `OPTIONAL`, I can enroll an authenticator from my Account page by scanning a QR code.
  - *AC:* Enrollment completes only after a valid code from the new device; 10 recovery codes are shown once; other sessions are revoked; enrolling while already enrolled returns `409 TOTP_ALREADY_ENROLLED`; the card is hidden and the API returns `403 TOTP_NOT_AVAILABLE` when the effective policy is `NOT_AVAILABLE`.
- **US-32 (Mandatory Enrollment):** As a user whose effective policy is `MANDATORY` and who has not enrolled, I am required to enroll at signup or at my next login before I can use the application.
  - *AC:* No session token is issued until enrollment is confirmed; abandoning the flow leaves the account unenrolled and the next login requires enrollment again; challenge limits from Section 11.3.7 apply.
- **US-33 (Login with TOTP or Recovery Code):** As an enrolled user, I sign in with my password and then a TOTP code or a recovery code.
  - *AC:* Wrong password keeps the V1 generic error; a wrong code returns a generic error; 5 wrong codes or 5 minutes invalidate the challenge; a used recovery code cannot be reused; an already-accepted TOTP code cannot be replayed; dormant enrollments (`NOT_AVAILABLE`) are not requested.
- **US-34 (Change Device):** As an enrolled user, I can move my enrollment to a new device from my Account page.
  - *AC:* Requires a current TOTP or recovery code, then a valid code from the new device; the old device stops working immediately; recovery codes remain valid; other sessions are revoked.
- **US-35 (Manage Recovery Codes):** As an enrolled user, I can see how many recovery codes remain and regenerate them.
  - *AC:* Regeneration requires a TOTP or recovery code, invalidates all previous codes, and shows the new codes once.
- **US-36 (Unenroll When Optional):** As an enrolled user whose effective policy is `OPTIONAL`, I can disable two-factor authentication.
  - *AC:* Requires a TOTP or recovery code; removes the device and recovery codes; under `MANDATORY` the action is hidden and the API returns `409 TOTP_UNENROLL_NOT_ALLOWED`.
- **US-37 (TOTP on Change Password):** As an enrolled user, changing my password requires my current password and a TOTP or recovery code.
  - *AC:* A missing code returns `400 VERIFICATION_REQUIRED`; a wrong code returns `400 VERIFICATION_FAILED` and counts toward the step-up failure limit.
- **US-38 (Admin Reset of Another User's TOTP):** As an Admin, I can reset another user's TOTP enrollment when they have lost their device and recovery codes.
  - *AC:* Requires Admin re-authentication (own TOTP/recovery code if enrolled, otherwise own password); removes the target's device and recovery codes and revokes the target's sessions; targeting self returns `409 TOTP_SELF_RESET_NOT_ALLOWED`; a target with `MANDATORY` policy must re-enroll at next login.
- **US-39 (Operations Emergency Reset):** As an operator, I can reset a locked-out user's TOTP through configuration at startup.
  - *AC:* Setting `APP_SECURITY_TOTP_RESET_EMAIL` removes that user's enrollment and recovery codes, revokes their sessions, and logs a `WARN` entry; an unknown email logs a warning and startup continues; repeating the restart is harmless.

### 11.5 Logical REST API Additions (V2)

**Auth (public; second-step endpoints are authorized by the login challenge token, not a JWT):**
- `POST /api/auth/signup` — Unchanged request; rejects non-allowed domains (`400 EMAIL_DOMAIN_NOT_ALLOWED`). Response gains `status`: `AUTHENTICATED` (V1 token + user) or `ENROLLMENT_REQUIRED` (`challenge_token`, `challenge_expires_at`).
- `POST /api/auth/login` — Response gains `status`: `AUTHENTICATED` (token + user), `TOTP_REQUIRED`, or `ENROLLMENT_REQUIRED` (`challenge_token`, `challenge_expires_at`).
- `POST /api/auth/login/verify` — (`challenge_token`, `code` | `recovery_code`) → `AUTHENTICATED` (plus `recovery_codes_remaining` when a recovery code was used).
- `POST /api/auth/login/enrollment/start` — (`challenge_token`) → `otpauth_uri`, `manual_key`.
- `POST /api/auth/login/enrollment/confirm` — (`challenge_token`, `code`) → `AUTHENTICATED` plus `recovery_codes`.

**Account (authenticated, including `PENDING`):**
- `GET /api/account/me` — Adds `two_factor`: `policy`, `enrolled`, `enrolled_at`, `recovery_codes_remaining`.
- `POST /api/account/totp/enrollment/start` → `otpauth_uri`, `manual_key`.
- `POST /api/account/totp/enrollment/confirm` — (`code`) → `recovery_codes` + fresh token.
- `POST /api/account/totp/device-change/start` — (`code` | `recovery_code`) → `otpauth_uri`, `manual_key` for the new device.
- `POST /api/account/totp/device-change/confirm` — (`code` from the new device) → fresh token.
- `POST /api/account/totp/recovery-codes/regenerate` — (`code` | `recovery_code`) → `recovery_codes`.
- `POST /api/account/totp/unenroll` — (`code` | `recovery_code`) → fresh token; `409 TOTP_UNENROLL_NOT_ALLOWED` under `MANDATORY`.
- `POST /api/account/change-password` — Adds `code` | `recovery_code`, required when enrolled and the effective policy is not `NOT_AVAILABLE`.

**Admin (`ADMIN` only):**
- `GET /api/admin/users` — Each row adds `two_factor_enrolled`.
- `POST /api/admin/users/{id}/totp/reset` — (`code` | `recovery_code` | `password` for the acting Admin) → `204 No Content`.

### 11.6 Error Codes (V2 Additions)

| HTTP Status | Error Codes |
|---|---|
| `400 Bad Request` | `EMAIL_DOMAIN_NOT_ALLOWED`, `VERIFICATION_REQUIRED`, `VERIFICATION_FAILED` |
| `401 Unauthorized` | `TOTP_CODE_INVALID` (login second step), `MFA_CHALLENGE_INVALID` (expired, used, or locked challenge) |
| `403 Forbidden` | `TOTP_NOT_AVAILABLE` |
| `409 Conflict` | `TOTP_ALREADY_ENROLLED`, `TOTP_NOT_ENROLLED`, `TOTP_UNENROLL_NOT_ALLOWED`, `TOTP_SELF_RESET_NOT_ALLOWED`, `TOTP_SETUP_EXPIRED` |

### 11.7 Email Verification (Refines Backlog A.3)

#### 11.7.1 Activation & SMTP Configuration

- **Disabled by default** (`app.security.email-verification.enabled=false`): signup behaves as in V1 (creates `PENDING`).
- **SMTP is configured** when `app.mail.host` is set; it is used by email verification and password reset (Section 11.12). **Enabling verification requires SMTP to be configured.** A configured SMTP requires `app.public-base-url` and the settings `app.mail.host`, `app.mail.port`, `app.mail.username`, `app.mail.password`, `app.mail.security` (`NONE` / `SSL` / `STARTTLS`), `app.mail.from-address`, and `app.mail.from-name` (Section 11.1). Missing or invalid settings fail startup.
- **Port defaults** by security mode: `SSL` → `465`, `STARTTLS` → `587`, `NONE` → `25`.
- **Existing accounts are never affected** by enabling the feature (including the bootstrap Admin); only new signups are verified.

#### 11.7.2 Lifecycle & `EMAIL_VERIFICATION` State

- A new role value **`EMAIL_VERIFICATION`** precedes `PENDING`: `EMAIL_VERIFICATION` → `PENDING` → `RECRUIT` / `MANAGER` / `ADMIN`. `account_status` remains `ACTIVE` / `DISABLED`.
- **Signup:** After the allowed-domain check (Section 11.2) and duplicate-email check, the account is created as `EMAIL_VERIFICATION`, a verification email is sent, and the user is signed in and routed to the Account page with a *"Check your email"* banner.
- **Restricted access while unverified:** The user can sign in but is limited to the Account page: verification banner, **Resend verification email**, view/edit name and start date, and logout. Every other screen and API returns `403 EMAIL_NOT_VERIFIED`. TOTP is not available in this state.
- **Verification link:** `{app.public-base-url}/verify-email?token=…`. The page **requires sign-in**; an unauthenticated visitor signs in first and is returned to the link. The page then asks for the **account password** again before verifying. The token must belong to the signed-in account — a link opened by a different account is rejected — so someone else's email address cannot be activated without that account's password.
- **On success:** The account moves to **`PENDING`** (V1 Pending-Role Gate applies), the token is consumed, the user's other sessions are revoked, and the current user receives a fresh session. If the `PENDING` effective TOTP policy is `MANDATORY` (Section 11.3.1), forced enrollment runs immediately.

#### 11.7.3 Link, Resend & Expiry Rules

- Tokens are single-use, random, and stored only as hashes. Resending a link invalidates the previous one.
- **Wrong password on the verify page:** returns `400 VERIFICATION_PASSWORD_INVALID`; after 5 wrong passwords the link is invalidated and the user must resend a new one.
- **Resend limits** (shared between the user and Admins): at most 1 per minute and 5 per day per account (`429 VERIFICATION_RESEND_LIMITED` with the wait time in the message).
- **24-hour account expiry:** An account still in `EMAIL_VERIFICATION` 24 hours after signup expires; resending does **not** extend this deadline. Expired accounts are hard-deleted by the cleanup job (every `app.cleanup.interval`, default 15 minutes), which frees the email address.
- **Re-signup:** Signing up with the email of an expired but not yet purged `EMAIL_VERIFICATION` account replaces that account (new name, password, link, and 24-hour deadline). Within the 24 hours, signup returns the V1 `409 DUPLICATE_EMAIL`.
- **Feature disabled later:** Existing unverified accounts can still verify with an already-sent link, but no new links can be sent; they expire and are purged normally.

#### 11.7.4 Admin Handling

- **Manage Users** includes `Email verification` as a role filter pill, and the Admin Dashboard shows an **Awaiting Email Verification** count card.
- Admins **cannot assign a role** to an `EMAIL_VERIFICATION` account (`409 EMAIL_NOT_VERIFIED`) and cannot mark an email as verified manually.
- Admins can **resend the verification email** (same limits) and **delete** an `EMAIL_VERIFICATION` account (confirmation dialog). Only `EMAIL_VERIFICATION` accounts can be deleted; other users have diary data (`409 USER_DELETE_NOT_ALLOWED`).

#### 11.7.5 Delivery Failures & SMTP Connectivity

- **Signup send failure:** If the SMTP server cannot be reached or rejects the message, the signup is rolled back and the user sees `503 EMAIL_DELIVERY_FAILED` with a human-readable message (*"We couldn't send your verification email right now, so your account was not created. Please try again in a few minutes. Contact an administrator for help if this continues."*). A resend failure returns the same error code with a resend-specific message.
- Each delivery failure (signup or resend) records an **Admin notification** (Section 11.8), committed independently of the rolled-back signup, because a failing mail server can block every new signup and needs a fast Admin response. Bounces after successful SMTP delivery are out of scope.
- **Connectivity check:** While SMTP is configured, the system tests SMTP connectivity at startup and every `app.mail.health-check-interval` (default 15 minutes). A failed check never blocks startup.
- **Dashboard warning:** While the latest check has failed, the Admin Dashboard shows a warning banner with the last check time and a short reason.
- A connectivity notification is created only when the status changes to failed (not on every failed check).

### 11.8 Admin Notifications

- **Entity:** `timestamp` (created), `type`, `description` (human-readable; never contains passwords or stack traces), acknowledgment state (`acknowledged_at`, `acknowledged_by`). V2 types: `EMAIL_DELIVERY_FAILURE` and `SMTP_CONNECTIVITY_FAILURE`; more types may be added later.
- **Notifications page (`/admin/notifications`, `ADMIN` only):** Paginated list (newest first, default 20 rows/page, options 10/20/50) showing timestamp, type, description, and acknowledgment; **Unacknowledged** / **All** filter (default Unacknowledged); **Acknowledge**, **Acknowledge all**, and **Delete** actions.
- **Acknowledge** does not delete: it records who acknowledged and when, and removes the notification from the counts. Acknowledgment is shared by all Admins.
- **Delete** is a separate confirmed action that permanently removes a notification (acknowledged or not). Notifications are otherwise kept indefinitely.
- **Counts:** The Admin Dashboard shows an **Unacknowledged Notifications** count card linking to the page, and the Admin navigation item shows the same count as a badge.

### 11.9 User Stories & Acceptance Criteria (V2 — Email Verification & Admin Notifications)

- **US-40 (Email Verification Configuration):** As an operator, I can enable email verification by configuring SMTP and the public base URL.
  - *AC:* Disabled by default; when enabled, missing/invalid SMTP or base-URL settings fail startup; port defaults by security mode; sender name and port are configurable; existing accounts are unaffected.
- **US-41 (Signup into Email Verification):** As a new user, when verification is enabled my account starts in `EMAIL_VERIFICATION` and I receive a verification email.
  - *AC:* I am signed in and limited to the Account page with a verification banner; other APIs return `403 EMAIL_NOT_VERIFIED`; TOTP is not available.
- **US-42 (Verify Email):** As an unverified user, I verify my email by opening the link while signed in to my account.
  - *AC:* Unauthenticated visitors sign in first and return to the link; the page requires the account password (5 wrong passwords invalidate the link); a token from another account, an invalid, used, or superseded token returns `400 VERIFICATION_LINK_INVALID`; success moves the account to `PENDING`, revokes other sessions, and starts forced TOTP enrollment when the `PENDING` policy is `MANDATORY`.
- **US-43 (Resend Verification Email):** As an unverified user or an Admin, I can resend the verification email.
  - *AC:* The previous link stops working; limits of 1 per minute and 5 per day return `429 VERIFICATION_RESEND_LIMITED`; the 24-hour deadline is not extended.
- **US-44 (Unverified Account Expiry):** As an operator, I want unverified accounts to expire so abandoned signups do not reserve email addresses.
  - *AC:* Accounts still unverified 24 hours after signup are hard-deleted by the cleanup job; re-signup with an expired, not yet purged email replaces the account; within 24 hours signup returns `409 DUPLICATE_EMAIL`.
- **US-45 (Admin Handling of Unverified Accounts):** As an Admin, I can see, count, resend to, and delete unverified accounts but cannot activate them.
  - *AC:* Role filter and Dashboard count include `EMAIL_VERIFICATION`; role assignment returns `409 EMAIL_NOT_VERIFIED`; delete works only for `EMAIL_VERIFICATION` accounts (`409 USER_DELETE_NOT_ALLOWED` otherwise).
- **US-46 (Delivery Failure Handling):** As a new user, if the verification email cannot be sent I see a clear message and no half-created account remains.
  - *AC:* Signup rolls back with `503 EMAIL_DELIVERY_FAILED` and a human-readable message; an `EMAIL_DELIVERY_FAILURE` Admin notification is still recorded.
- **US-47 (SMTP Connectivity Monitoring):** As an Admin, I am warned on the Dashboard when the mail server is unreachable.
  - *AC:* Checks run at startup and every configured interval while enabled; the Dashboard warning shows while the latest check failed and clears on recovery; one `SMTP_CONNECTIVITY_FAILURE` notification per change to failed.
- **US-48 (Admin Notifications):** As an Admin, I can review, acknowledge, and delete system notifications.
  - *AC:* Paginated list with Unacknowledged/All filter; acknowledge records who/when and removes the item from counts without deleting it; Acknowledge all; delete is separate and confirmed; Dashboard card and nav badge show the unacknowledged count.

### 11.10 Logical REST API Additions (V2 — Email Verification & Notifications)

- `POST /api/auth/signup` — When verification is enabled, creates `EMAIL_VERIFICATION` and sends the email; `503 EMAIL_DELIVERY_FAILED` on send failure.
- `POST /api/account/verify-email` — (`token`, `password`) Authenticated; token must belong to the caller → `AUTHENTICATED` (fresh token, role `PENDING`) or `ENROLLMENT_REQUIRED` (Section 11.5).
- `POST /api/account/resend-verification` — Caller must be `EMAIL_VERIFICATION`.
- `GET /api/account/me` — Adds `email_verification_expires_at` while unverified.
- `GET /api/admin/users?role=EMAIL_VERIFICATION` — Role filter accepts the new value.
- `POST /api/admin/users/{id}/resend-verification` — `ADMIN` only.
- `DELETE /api/admin/users/{id}` — `ADMIN` only; `EMAIL_VERIFICATION` accounts only.
- `GET /api/admin/notifications?acknowledged=&page=&size=` — `ADMIN` only; newest first.
- `POST /api/admin/notifications/{id}/acknowledge`, `POST /api/admin/notifications/acknowledge-all`, `DELETE /api/admin/notifications/{id}` — `ADMIN` only.
- `GET /api/dashboard` (Admin) — Adds a filter-independent `system` object (Section 11.17) with `pending_accounts_count`, `awaiting_email_verification_count`, `unacknowledged_notifications_count`, and `smtp_status` (`status`, `last_checked_at`, `message`; present only when SMTP is configured).

### 11.11 Error Codes (V2 — Email Verification & Notifications)

| HTTP Status | Error Codes |
|---|---|
| `400 Bad Request` | `VERIFICATION_LINK_INVALID`, `VERIFICATION_PASSWORD_INVALID` |
| `403 Forbidden` | `EMAIL_NOT_VERIFIED` (restricted access while unverified) |
| `409 Conflict` | `EMAIL_NOT_VERIFIED` (Admin role assignment), `USER_DELETE_NOT_ALLOWED`, `EMAIL_ALREADY_VERIFIED` |
| `429 Too Many Requests` | `VERIFICATION_RESEND_LIMITED` |
| `503 Service Unavailable` | `EMAIL_DELIVERY_FAILED` |

### 11.12 Password Reset by Email

- **Availability:** Only while SMTP is configured (Section 11.7.1); otherwise the **Forgot password?** link is hidden and the endpoints return `404`.
- **Request:** `/login` shows **Forgot password?** → `/forgot-password`, where the user enters an email. The response is always the same: *"If an account exists for this email, we've sent a password reset link. Contact an administrator for help if you don't receive it."* — it never reveals whether the email is registered, and no TOTP is asked at this step.
- **Eligibility:** Only `ACTIVE` accounts with a role (`PENDING`, `RECRUIT`, `MANAGER`, `ADMIN`). `DISABLED` and `EMAIL_VERIFICATION` accounts receive no email but get the same response.
- **Limits:** At most 1 request per minute and 5 per day per account; requests over the limit are silently ignored (same response). A new request invalidates the previous link.
- **Link:** `{app.public-base-url}/reset-password?token=…`, valid for **30 minutes**, single use, no sign-in required. The page asks for the new password twice (V1 password rules) and, if the user is enrolled in TOTP under an effective policy other than `NOT_AVAILABLE`, a TOTP or recovery code. 5 wrong codes invalidate the link.
- **On success:** The password is replaced, any pending temporary password and forced change (Section 11.13) are cleared, **all sessions are revoked**, and the user signs in again. A *"Your password was changed"* email is sent after commit.
- **Send failures:** The request response is unchanged; an `EMAIL_DELIVERY_FAILURE` Admin notification is recorded (Section 11.8). A failed confirmation email does not undo the reset.

### 11.13 Admin-Set Temporary Password & Forced Change

- **Set password:** On the Admin user detail page, **Set password** opens a dialog with a password field and **Generate** button (random password meeting V1 rules, shown once for copying). The Admin re-authenticates as for TOTP reset (Section 11.3.5: TOTP if enrolled, otherwise password). It works without SMTP; the Admin communicates the password to the user.
- **Targets:** Any account except `EMAIL_VERIFICATION` accounts and the Admin's own (Admins use Change password). The target's sessions are revoked; TOTP enrollment is kept.
- **Temporary password:** Expires **24 hours** after it is set. Signing in with an expired temporary password returns `401 TEMPORARY_PASSWORD_EXPIRED`: *"Your temporary password has expired. Contact an administrator for help."*
- **Forced change at next login:** The change is part of the **login workflow, not the Account page**. After the password and (if required) TOTP steps, login returns `PASSWORD_CHANGE_REQUIRED`; the user sees only a **Set new password** screen (new password twice; the current password is not asked again; the new password must differ from the temporary one). Forced TOTP enrollment, if required, follows. No session exists until these steps complete.
- **Help text:** Login, reset, and verification pages that end in a state the user cannot fix (expired temporary password, invalid link, delivery failure) add *"Contact an administrator for help."* Admin email addresses are never shown.

### 11.14 User Stories & Acceptance Criteria (V2 — Password Reset)

- **US-49 (Request Password Reset):** As a user who forgot my password, I can request a reset link by email.
  - *AC:* Available only while SMTP is configured; identical response for unknown, disabled, unverified, and rate-limited requests; 1/min and 5/day limits; new request invalidates the previous link; delivery failure records an Admin notification.
- **US-50 (Reset Password via Link):** As a user, I can set a new password from the emailed link.
  - *AC:* 30-minute single-use link; new password twice; TOTP or recovery code required when enrolled (5 wrong codes invalidate the link); success revokes all sessions, clears any temporary password, and sends a confirmation email.
- **US-51 (Admin Sets Temporary Password):** As an Admin, I can set a temporary password for a user and communicate it to them.
  - *AC:* Requires Admin re-authentication; not allowed for `EMAIL_VERIFICATION` accounts or self (`409 PASSWORD_SET_NOT_ALLOWED`); revokes target sessions; TOTP kept; Generate shows the password once.
- **US-52 (Forced Password Change at Login):** As a user with a temporary password, I must set my own password while signing in.
  - *AC:* Login returns `PASSWORD_CHANGE_REQUIRED` after password and TOTP; only the Set new password screen is reachable; the new password must differ from the temporary one; forced TOTP enrollment follows if required; a temporary password older than 24 hours returns `401 TEMPORARY_PASSWORD_EXPIRED` with the help text.

### 11.15 Logical REST API Additions (V2 — Password Reset)

- `GET /api/auth/options` — Public; returns `password_reset_available` (SMTP configured) so the login page can show **Forgot password?**.
- `POST /api/auth/password-reset/request` — Public (`email`) → always `202`.
- `GET /api/auth/password-reset/{token}` — Public; `{ valid, totp_required }` without consuming the token.
- `POST /api/auth/password-reset/confirm` — Public (`token`, `new_password`, optional `code` / `recovery_code`) → `204`.
- `POST /api/auth/login` — `status` gains `PASSWORD_CHANGE_REQUIRED` (`challenge_token`, `challenge_expires_at`); `401 TEMPORARY_PASSWORD_EXPIRED`.
- `POST /api/auth/login/password-change` — (`challenge_token`, `new_password`) → `AUTHENTICATED` or `ENROLLMENT_REQUIRED`.
- `POST /api/admin/users/{id}/password` — `ADMIN` only (`new_password`, Admin verification) → `204`.

### 11.16 Error Codes (V2 — Password Reset)

| HTTP Status | Error Codes |
|---|---|
| `400 Bad Request` | `PASSWORD_RESET_LINK_INVALID`, `PASSWORD_REUSE_NOT_ALLOWED` (new password equals temporary password), existing `VERIFICATION_FAILED` (wrong TOTP / Admin re-authentication) |
| `401 Unauthorized` | `TEMPORARY_PASSWORD_EXPIRED` |
| `409 Conflict` | `PASSWORD_SET_NOT_ALLOWED` |

### 11.17 Dashboard Layout — Scope-Independent Counters (V2)

- **Rule:** On the Admin and Manager Dashboards, counters and warnings that do **not** depend on the Recruit / Department filters are shown in a **System** row **above** the filter bar, and are never recalculated when the filters change. Counters below the filter bar are those the filters apply to.
- **Admin System row (V2):** SMTP connectivity warning banner (Section 11.7.5), **Pending Accounts**, **Awaiting Email Verification**, and **Unacknowledged Notifications** count cards, each linking to its filtered list.
- **Manager System row:** Empty in V2 (hidden); future Manager counters that ignore the Recruit filter go here.
- **API:** `GET /api/dashboard` returns these values in a separate `system` object that ignores `recruit_id` / `department_id`.

### 11.18 Dashboard Breakdown Pie Charts (Partially Refines Backlog D.16)

- **Scope:** Recruit, Manager, and Admin Dashboards. The **Tasks by Priority**, **Blocked Tasks by Priority**, and **Open Issues by Severity** breakdown cards render as **pie charts**; the underlying counts, privacy rules, and Recruit/Department filters are unchanged (they sit below the filter bar, Section 11.17).
- **Slices:** Tasks by Priority and Blocked Tasks by Priority — `Low` / `Medium` / `High`; Open Issues by Severity — `Low` / `Medium` / `High` / `Critical`. Slice colors match the existing priority/severity chip colors.
- **Legend with counts:** Each chart has a legend listing every category with its count (e.g. *High — 5*), including categories with `0` (no slice drawn). The legend is the accessible text alternative to the chart.
- **Tooltip:** Hovering a slice shows the label, count, and percentage.
- **Empty state:** When every count is `0`, the card shows *"No tasks"* / *"No open issues"* instead of an empty chart.
- **US-53 (Dashboard Pie Charts):** As any Dashboard user, I see Tasks by Priority and Open Issues by Severity as pie charts with count legends.
  - *AC:* Charts respect the current filters; legends list all categories with counts (including zero); tooltips show count and percentage; all-zero data shows the empty-state text; no API change.

### 11.19 Admin-Managed Departments & Task Categories (Refines Backlog B.5)

#### 11.19.1 Pages

- **Departments (`/admin/departments`, `ADMIN` only):** Table with `Name`, `Code`, `Status` (`Active` / `Inactive`), `Users` (count), `Actions`; Name/Code search and Status pills; standard pagination (default 20, options 10/20/50). Actions: **Create**, **Edit**, **Deactivate** / **Reactivate**, and **Delete** (only when unused).
- **Task Categories (`/admin/task-categories`, `ADMIN` only):** Table with `Name`, `Code`, `Scope` (`Global` or a department), `Status`, `Tasks` (count), `Actions`; Scope and Status filters; same actions and pagination.

#### 11.19.2 Fields & Validation

- **Department:** `code` — uppercase letters, digits, `_`; unique; immutable after creation. `name` — unique (case-insensitive); editable.
- **Task Category:** `code` — same format; unique; immutable. `name` — unique (case-insensitive) within its scope; editable. `scope` — `Global` (`department_id = NULL`) or one department; changeable only while the category has no tasks.

#### 11.19.3 Delete vs. Deactivate

- **Delete** is allowed only for unused items; otherwise `409 REFERENCE_DATA_IN_USE` and the UI offers **Deactivate** instead.
  - A department is in use if any user, any published/shared record (`department_id` stamp), or any task category references it.
  - A category is in use if any task (including drafts) references it.
- **Deactivate / Reactivate** never changes existing data. There is no last-active guard: Admins can always create or reactivate items, so deactivating everything is not a dead end.

#### 11.19.4 Effects of Deactivation

- **Inactive department:**
  - Not offered when assigning a role/department to a user (`400 DEPARTMENT_INACTIVE` if submitted); existing users stay in it and keep working.
  - Its department-scoped categories are not offered for tasks, even if those categories are active.
  - Still listed in Dashboard, log, report, and Manage Users filters, labeled *Inactive*, so history stays reachable.
- **Inactive category:**
  - Not offered when creating a task or changing a task's category (`400 CATEGORY_INACTIVE` if submitted).
  - Existing tasks keep it and show it with an *Inactive* label; saving a task without changing its category is allowed.
  - Still listed in Task Log and report filters, labeled *Inactive*.
- **Category choices for a task:** Active global categories plus active categories of the Recruit's department, only while that department is active.

#### 11.19.5 User Stories & Acceptance Criteria

- **US-54 (Manage Departments):** As an Admin, I can create, rename, deactivate, reactivate, and delete departments.
  - *AC:* Code unique and immutable; name unique; delete only when unused (`409 REFERENCE_DATA_IN_USE`); inactive departments are not assignable to users but existing users are unaffected; inactive departments stay in filters labeled *Inactive*.
- **US-55 (Manage Task Categories):** As an Admin, I can create, rename, rescope, deactivate, reactivate, and delete global or department task categories.
  - *AC:* Name unique within scope; scope change only without tasks; delete only when unused; inactive categories are not selectable for new or re-categorized tasks; existing tasks keep and display them.
- **US-56 (Category Choices for Tasks):** As a Recruit, I only see usable categories when creating or editing a task.
  - *AC:* Active global categories plus active categories of my department while my department is active; a task's current inactive category is shown read-only until changed.

#### 11.19.6 Logical REST API Additions

- `GET /api/departments?include_inactive=` — Existing endpoint; default unchanged (active only); `include_inactive=true` for filters (each item gains `active`).
- `GET /api/task-categories?include_inactive=` — Existing endpoint; default returns categories selectable by the caller (Section 11.19.4); `include_inactive=true` returns all for filters.
- `GET /api/admin/departments?q=&active=&page=&size=` / `POST /api/admin/departments` / `PATCH /api/admin/departments/{id}` (`name`, `version`) / `POST /api/admin/departments/{id}/deactivate` / `POST /api/admin/departments/{id}/reactivate` / `DELETE /api/admin/departments/{id}` — `ADMIN` only.
- `GET /api/admin/task-categories?q=&department_id=&global=&active=&page=&size=` / `POST /api/admin/task-categories` / `PATCH /api/admin/task-categories/{id}` (`name`, `department_id`, `version`) / `POST …/{id}/deactivate` / `POST …/{id}/reactivate` / `DELETE /api/admin/task-categories/{id}` — `ADMIN` only.

#### 11.19.7 Error Codes

| HTTP Status | Error Codes |
|---|---|
| `400 Bad Request` | `DEPARTMENT_INACTIVE`, `CATEGORY_INACTIVE`, `CATEGORY_NOT_AVAILABLE` (department category of another or inactive department) |
| `409 Conflict` | `REFERENCE_DATA_IN_USE`, `DUPLICATE_CODE`, `DUPLICATE_NAME`, `CATEGORY_SCOPE_LOCKED` (scope change with tasks), existing `OPTIMISTIC_LOCK_CONFLICT` |

### 11.20 Work Management & Collaboration (Refines Backlog C.6–C.10, C.12; C.11 Dropped)

> **Scope:** Backlog items 6, 7, 8, 9, 10, and 12. Item 11 (*Task Hierarchies*) is **removed from V2** to avoid over-complication.

#### 11.20.1 Task Creator & Assignee (C.9 Foundation)

- **Rename:** On **tasks only**, `owner` / `owner_id` is renamed to `creator` / `creator_id`, and a new required `assignee` / `assignee_id` is added. Issues, Feedback, and Notes keep `owner`. The rename is deliberate: any page, query, filter, or test still referring to a task `owner` fails to compile or run, so missed call sites are found rather than silently mis-scoped.
- **Values:** Recruit-created tasks and all existing (migrated) tasks have `creator = assignee = Recruit`. Manager-created tasks have `creator = Manager`, `assignee = Recruit`.
- **Scoping (all task pages, filters, dashboard counts, reports, CSV):**
  - `RECRUIT` sees tasks where `assignee = me` (plus own drafts, where `creator = assignee = me`).
  - `MANAGER` and `ADMIN` scoping is unchanged (`manager_id` / department stamps), excluding drafts.
  - The **Recruit** filter on Manager/Admin pages filters by `assignee`. Task tables and CSV show `Assignee` and, when different, `Created by`.

#### 11.20.2 Manager-Assigned Tasks (C.9)

- A Manager creates a task for one of **their assigned recruits** (`/tasks/new` with an Assignee picker). It is created published in `TODO`, never `DRAFT`; `department_id` / `manager_id` are stamped from the assignee at creation.
- **Assignee (Recruit)** can advance status, link issues, log time, and comment; cannot edit details or delete.
- **Creator (Manager)** can edit title, description, priority, category, and due date while not `COMPLETED`, and delete while `TODO` with no time entries, comments, or links. If the Manager loses the recruit (handover), the new Manager gains these rights.
- Admins cannot create tasks.

#### 11.20.3 Task ↔ Issue Links & `BLOCKED` (C.6)

- Many-to-many links between Tasks and Issues; both records must have the same Recruit (task `assignee` = issue `owner`). The Recruit links/unlinks from either detail page.
- **Linking from either side:** Task Details offers **Link issue** (existing or new issue); Issue Details offers **Link task** (existing task) and **New task** (creates a Recruit task — draft or published — and links it in one step). Both create the same link with the same blocking effect. New links need a non-closed issue (`OPEN` / `IN_PROGRESS`) and a task that is not `COMPLETED` (`409 LINK_TARGET_CLOSED`); existing links stay visible after either record closes.
- **Draft rule:** Draft **tasks** can be linked; draft **issues** cannot (`400 ISSUE_DRAFT_NOT_LINKABLE`). A linked draft task stays `DRAFT`; on publish it enters `BLOCKED` directly if any linked issue is open.
- **Blocking:** Linking an open (`OPEN` / `IN_PROGRESS`) issue to a `TODO` or `IN_PROGRESS` task moves it to `BLOCKED`. Moving a task to `BLOCKED` manually requires linking an existing open issue or creating a new linked `OPEN` issue in the same request. While any linked issue is open, the task stays `BLOCKED`. When the last one is `RESOLVED` or unlinked, the task moves to `IN_PROGRESS` automatically. `BLOCKED` → `COMPLETED` is not allowed directly.
- **State machine (forward-only, as V1):** `DRAFT → TODO → IN_PROGRESS → COMPLETED`, plus `TODO/IN_PROGRESS ⇄ BLOCKED` (exit only by automatic unblocking).
- **Display:** Task Details lists linked issues (title + status); Issue Details lists linked tasks. Managers see only links between published records.

#### 11.20.4 Comments & Manager Close (C.7)

- **Comments:** Flat, chronological, plain text (max 2,000 characters) on published Tasks and Issues, submitted Feedback, and Shared Notes.
- **Who:** The Recruit (task assignee / record owner), the record's stamped Manager, and a task's creator. Admins read only.
- **Edit/delete:** The author can edit or delete their comment within **15 minutes**; afterwards it is immutable. Closed or completed records accept no new comments.
- **Manager close:** Managers get **Acknowledge & close** on Feedback and Shared Notes (optional comment in the same request). Recruits can still close them as in V1.

#### 11.20.5 Activity / Audit History (C.8)

- Records who, when, field, old value, and new value for every change to Tasks, Issues, Feedback, and Notes, including status changes, links, comment add/edit/delete, and time entries. Automatic transitions (e.g. auto-unblock) are recorded with the triggering user.
- A **History** tab on each detail page. Entries made while a record was a draft are visible only to its creator. History is append-only and kept indefinitely.

#### 11.20.6 Due Dates & Time Tracking (C.10)

- **Due date:** Optional on tasks. A task is **overdue** if past its due date and not `COMPLETED`; overdue tasks show their due date in red in the Task Log and Task Details and an **Overdue** badge on board cards, and dashboards add an **Overdue** count (below the filter bar; respects filters).
- **Estimate:** Optional estimate in hours.
- **Time entries:** The assignee logs entries (`date`, `minutes`, optional `note`); the task shows total time. The author can edit/delete their own entries until the task is `COMPLETED`.
- **Exports:** Task CSV adds `Due Date`, `Estimate (h)`, and `Time Spent (h)` columns.

#### 11.20.7 Kanban Task Board (C.12)

- `/tasks/board` with columns `To Do`, `In Progress`, `Blocked`, `Completed`; Recruits also see a private `Drafts` column.
- **Recruits** drag cards; drops follow the state machine (invalid drops snap back with a message). Dropping into `Blocked` opens the link-an-issue dialog. Cards are ordered by priority, then due date (no manual ordering).
- **Managers and Admins** see a read-only board with the same Recruit (and Admin Department) filter as the Task Log. Board and Task Log share filters.

#### 11.20.8 User Stories & Acceptance Criteria

- **US-57 (Creator & Assignee):** Tasks have a creator and an assignee; all task views scope Recruits by assignee. *AC:* Migrated tasks have creator = assignee; no task code path refers to `owner`.
- **US-58 (Manager-Assigned Task):** As a Manager, I create a task for one of my recruits. *AC:* Created in `TODO`; recruit can only advance status, link, log time, comment; Manager edits details until `COMPLETED` and deletes while untouched `TODO`.
- **US-59 (Link & Block):** As a Recruit, I link my published issues to my tasks. *AC:* Draft issues rejected; open link blocks the task; resolving/unlinking the last open issue unblocks to `IN_PROGRESS`; draft task published with an open link enters `BLOCKED`.
- **US-60 (Comments):** Recruit and Manager discuss published records. *AC:* Admin read-only; 15-minute edit window; no comments on closed records.
- **US-61 (Manager Close):** As a Manager, I acknowledge and close Feedback and Shared Notes.
- **US-62 (History):** I see a field-level history on detail pages. *AC:* Draft-time history visible only to the creator; append-only.
- **US-63 (Due Dates & Time):** Tasks have due dates, estimates, and time entries. *AC:* Red due date in lists/details, Overdue badge on board cards, dashboard count; CSV columns added.
- **US-64 (Kanban Board):** As a Recruit, I move tasks on a board. *AC:* State machine enforced; `Blocked` drop opens link dialog; Managers/Admins read-only.

#### 11.20.9 Logical REST API Additions

- `POST /api/tasks` gains optional `assignee_id` (Manager only), `due_date`, `estimate_hours`; task DTOs return `creator`, `assignee`, `due_date`, `estimate_hours`, `time_spent_minutes`, `overdue`.
- `GET /api/tasks?assignee_id=&overdue=` (replaces `recruit_id` for tasks) and `GET /api/tasks/board` (same filters, grouped by status).
- `POST /api/tasks/{id}/links` (`issue_id` or `new_issue`, `version`) / `DELETE /api/tasks/{id}/links/{issueId}`; `GET /api/issues/{id}/tasks`.
- `POST /api/issues/{id}/links` (`task_id` or `new_task`, `version`) / `DELETE /api/issues/{id}/links/{taskId}` — same link and blocking rules as the task-side endpoints.
- `GET|POST /api/{tasks|issues|feedback|notes}/{id}/comments`; `PATCH|DELETE /api/comments/{id}`.
- `POST /api/feedback/{id}/acknowledge` and `POST /api/notes/{id}/acknowledge` (Manager; optional `comment`, `version`).
- `GET /api/{tasks|issues|feedback|notes}/{id}/history?page=&size=`.
- `GET|POST /api/tasks/{id}/time-entries`; `PATCH|DELETE /api/time-entries/{id}`.

#### 11.20.10 Error Codes

| HTTP Status | Error Codes |
|---|---|
| `400 Bad Request` | `ISSUE_DRAFT_NOT_LINKABLE`, `LINK_RECRUIT_MISMATCH`, `BLOCKED_REQUIRES_OPEN_ISSUE`, `INVALID_STATUS_TRANSITION`, `ASSIGNEE_NOT_YOUR_RECRUIT`, `COMMENT_EDIT_WINDOW_EXPIRED`, `RECORD_CLOSED` |
| `403 Forbidden` | `TASK_FIELD_NOT_EDITABLE` (assignee editing creator-controlled fields) |
| `409 Conflict` | `TASK_DELETE_NOT_ALLOWED`, `LINK_TARGET_CLOSED`, existing `OPTIMISTIC_LOCK_CONFLICT` |

### 11.21 Admin User Account Detail (V2)

- **Manage Users (`/admin/users`)** becomes a list only: Name, Email, Role, Department, Status (or verification deadline for `EMAIL_VERIFICATION`), and 2FA (On / Off). Rows have no action buttons; clicking a user opens the detail page. Filters are unchanged, plus the `Email verification` pill (Section 11.7.4).
- **User Account Detail (`/admin/users/:id`, `ADMIN` only)** — page title *User Account Detail*, breadcrumb back to Manage Users:
  - **Account:** name, email, signed-up date, account status, last sign-in, email-verified date.
  - **Role & assignment:** Role, Department (active only), Manager, with **Save** (V1 edit rules, including `transfer_open_items`).
  - **Security:** two-factor status and enrolled date, effective policy, unused recovery codes, password last changed, pending temporary password and its expiry, last session revocation; **Set password** and **Reset two-factor** (Admin re-authentication, Sections 11.3.5 and 11.10).
  - **Disable / Re-enable** (V1 handover modal for Managers).
  - **`EMAIL_VERIFICATION` accounts:** verification deadline and links sent today; Role & assignment and Security actions are unavailable; **Resend verification link** and **Delete** are offered (Section 11.7.4).
- **US-65 (User Account Detail):** As an Admin, I open one page per user that shows their account, assignment, and security state and holds every action for that user. *AC:* List rows have no actions; the page never shows secrets, hashes, or recovery codes (only their count); actions keep their existing re-authentication and confirmation rules.
- **API:** `GET /api/admin/users/{id}` returns the detail above; `GET /api/admin/users` rows add `totp_enrolled` and `verification_expires_at`. Existing Admin action endpoints are unchanged.

---

## 12. V3 Refined Specifications

**Status:** **Approved V3 requirements**, not yet scheduled for development (development starts only when explicitly triggered). These items refine Section 8.D; V2 behavior is unchanged. Anything not specified here or in Section 11 is not in scope (Section 9).

### 12.1 Onboarding Checklists (Refines Backlog D.15)

A **checklist** is a reusable list of task templates owned by one department. Running a checklist for a Recruit creates one task per template row, assigned to the Recruit exactly like a Manager-assigned task (Section 11.20.2). Each generated task records the checklist run it came from, so the Recruit, their Manager, and Admins can track progress per checklist.

#### 12.1.1 Checklist Header

| Field | Required | Validation / Rules |
|---|---|---|
| `name` | Yes | 1–100 characters; unique (case-insensitive) within the department. |
| `description` | No | Up to 1,000 characters. |
| `department_id` | Yes | Active department. Fixed after the checklist's first run (use **Duplicate** to reuse it elsewhere, Section 12.1.4). |
| `creation_mode` | Yes | `AUTO` or `MANUAL` (Section 12.1.5). |
| `enabled` | Yes | Default `false`. Enabling requires at least one template row and every row valid. Disabled checklists never generate tasks. |

#### 12.1.2 Task Template Rows (Details)

Each row holds the fields needed to create a task (Section 3, Section 11.20.6):

| Field | Required | Validation / Rules |
|---|---|---|
| `sort_order` | Yes | Display and generation order; rows can be reordered. |
| `title` | Yes | Same rules as task `title`. |
| `description` | No | Same rules as task `description`. |
| `category_id` | Yes (to enable) | Active task category that is Global or belongs to the checklist's department. |
| `priority` | Yes | Task priority enum. |
| `due_in_days` | No | Integer `≥ 0`. The generated task's `due_date` = generation date (in `APP_BUSINESS_TIME_ZONE`) + `due_in_days`. Empty means no due date. |
| `estimate_hours` | No | Same rules as task `estimate_hours`. |

#### 12.1.3 Checklist Runs

- A **run** records that a checklist generated tasks for one Recruit: `checklist_id`, `recruit_id`, `mode` (`AUTO` / `MANUAL`), `generated_by` (user, or *System* for `AUTO`), and `generated_at`.
- **No repeat runs:** at most one run per checklist and Recruit, in either mode (enforced by a unique constraint; a concurrent duplicate returns `409 CHECKLIST_ALREADY_RUN`).
- Each generated task stores `checklist_run_id`, so every task knows the checklist it came from and every Recruit knows the checklists connected to them. Runs are never deleted.
- **Edits affect future runs only:** changing the header or template rows, or disabling the checklist, never changes runs or tasks already generated.

#### 12.1.4 Managing Checklists

- **Who:** Admins manage checklists in every department. Managers manage checklists in **their own department** only (`404` on single-record ID reads/writes outside their department so existence is not leaked; `403 CHECKLIST_OUT_OF_SCOPE` when creating or filtering another department). Recruits cannot see the Checklists pages (`403`).
- **Pages:** **Checklists** list (Name, Department, Mode, Enabled, Rows, Runs; Admin Department filter) and a **Checklist editor** (header plus an ordered, editable table of template rows), with a **Runs** tab listing the Recruits it ran for, run date, mode, generated by, and progress.
- **Enable / Disable:** toggled on the list or editor.
- **Delete:** only while the checklist has no runs; otherwise disable it.
- **Category in use:** an Admin cannot deactivate or delete a task category that is used by a row of an **enabled** checklist (`409 REFERENCE_DATA_IN_USE`); disable the checklist or change the row first.
- **Duplicate (Admin only):** started from the **Duplicate** button on the checklist detail page (opened from the Checklists list). The dialog asks for the target department and name, and copies the header and all rows into a new, **disabled** checklist with no runs (name suffixed *(copy)* if it would clash).
  - **Category mapping:** a row keeps its category if it is Global. A department-scoped category is mapped to the active category in the target department with the same name (case-insensitive), if one exists.
  - **Missing categories:** the dialog lists rows whose category has no match and offers a checkbox **Also create missing categories in the target department** (default off). When ticked, each missing category is created as an active category scoped to the target department, with the same name and code `<source code>_<target department code>`, and the copied rows use it. When not ticked, those rows' categories are cleared and must be chosen before the copy can be enabled.
  - The copy and any created categories are saved in one transaction; a code clash returns `409 DUPLICATE_CODE` and nothing is saved.

#### 12.1.5 Task Generation

- **`AUTO` + enabled:** runs automatically when a Recruit first has **both** a department and a Manager — when an Admin activates a `RECRUIT` with a department and a Manager is selected or auto-assigned, or when a Recruit whose Manager was `NULL` receives one (first-Manager auto-claim, Section 2). It runs in the **same transaction** as that assignment; if generation fails, the assignment rolls back. Changing a Recruit's Manager within the department does not run checklists again. Enabling an `AUTO` checklist does not backfill Recruits already assigned.
- **`MANUAL` + enabled:** a Manager opens the checklist detail page (from the Checklists list), clicks **Generate for recruit**, picks one of **their assigned Recruits** in the checklist's department, and confirms (confirmation shows the number of tasks). Admins can pick any active Recruit in that department. Recruits the checklist has already run for are not selectable.
- **All or nothing:** a run creates every row's task or none.
- **Department moves** of Recruits are out of scope (Section 9) and trigger nothing.

#### 12.1.6 Generated Tasks

- Follow Manager-assigned task rules (Section 11.20.2, US-58): created published in `TODO`; `assignee` = Recruit; `creator` = the Recruit's Manager at generation time (for `MANUAL` runs too, including Admin-triggered ones); `department_id` / `manager_id` stamped from the Recruit; task `date` = generation date; fields copied from the template row.
- The Recruit advances status, links issues, logs time, and comments; they **cannot delete** checklist tasks. The Manager edits details until `COMPLETED` (including the estimate) and deletes while untouched `TODO` (Section 11.20.2). A deleted task drops out of the checklist's progress; the run remains.
- Task Details shows **From checklist: *name***. History records the creation as *Generated from checklist*.

#### 12.1.7 Progress Tracking

Progress is computed per run from its current tasks:

| Metric | Definition |
|---|---|
| **Tasks** | `COMPLETED` tasks / all tasks in the run |
| **Estimated hours** | Sum of `estimate_hours` of `COMPLETED` tasks / sum of `estimate_hours` of all tasks (no estimate = 0 h) |
| **Consumed hours** | Total time logged on the run's tasks, shown against the total estimate |
| **Overdue** | Count of overdue tasks in the run (Section 11.20.6) |

- **Recruit Dashboard:** one card per connected checklist, e.g. *Engineering Basics — 4 / 9 tasks · 10 / 24 h estimated done · 12.5 h logged · 1 overdue*, linking to the Task Log filtered by that checklist.
- **Manager / Admin Dashboard:** the same cards for the Recruit selected in the dashboard's Recruit filter; the checklist **Runs** tab shows the same progress for each Recruit.
- **Task Log & Board:** new **Checklist** filter (checklists connected to tasks in the user's scope). **Task CSV** adds a `Checklist` column.

#### 12.1.8 User Stories & Acceptance Criteria

- **US-67 (Manage Checklists):** As a Manager or Admin, I maintain checklists of task templates for a department. *AC:* Managers limited to their department; enable requires valid rows; delete only without runs; edits affect future runs only; Admin can duplicate from the checklist detail page to another department as a disabled copy, optionally creating missing department categories there.
- **US-68 (Automatic Generation):** As a Recruit, I receive my department's `AUTO` checklists when I first get a department and a Manager. *AC:* Only enabled `AUTO` checklists; same transaction as the assignment; no repeat runs; Manager change does not re-run.
- **US-69 (Manual Generation):** As a Manager, I generate a `MANUAL` checklist for one of my Recruits. *AC:* Enabled checklists only; already-run Recruits not selectable; concurrent duplicate returns `409`; Admin can generate for any Recruit in the department.
- **US-70 (Checklist Progress):** As a Recruit, Manager, or Admin, I track progress per checklist. *AC:* Tasks, estimated-hours, and consumed-hours metrics as defined; dashboard cards; Checklist filter on Task Log and Board; CSV column; Recruits cannot delete checklist tasks.

#### 12.1.9 Logical REST API Additions

- `GET|POST /api/checklists`; `GET|PUT|DELETE /api/checklists/{id}` (header + rows, `version`); `POST /api/checklists/{id}/duplicate` (Admin; `department_id`, `name`, `create_missing_categories`).
- `GET /api/checklists/{id}/runs`; `POST /api/checklists/{id}/runs` (`recruit_id`, `MANUAL` only).
- `GET /api/recruits/{id}/checklist-progress` (Recruit: self; Manager: own recruits; Admin: any).
- `GET /api/tasks?checklist_id=` and the board accept the same filter; task DTOs add `checklist` (`id`, `name`).

#### 12.1.10 Error Codes

| HTTP Status | Error Codes |
|---|---|
| `400 Bad Request` | `CHECKLIST_EMPTY`, `CHECKLIST_ROW_INVALID` (edit/enable), `CHECKLIST_DISABLED`, `CHECKLIST_MODE_AUTO`, `RECRUIT_NOT_IN_DEPARTMENT` |
| `403 Forbidden` | `CHECKLIST_OUT_OF_SCOPE` (creating/filtering another department; Recruit access) |
| `404 Not Found` | Single-record checklist read/write by a Manager outside their department |
| `409 Conflict` | `CHECKLIST_ALREADY_RUN`, `CHECKLIST_HAS_RUNS`, `CHECKLIST_NAME_TAKEN`, `CHECKLIST_INVALID` (generation), existing `OPTIMISTIC_LOCK_CONFLICT` |

#### 12.1.11 Out of Scope

Template versioning, checklist-level due dates, dependencies between rows, notifications on generation, re-running or backfilling checklists, and Recruit department moves.

### 12.2 Global Search, Multi-Tag Filtering & Dashboard Tag Cloud (Refines Backlog D.14)

#### 12.2.1 Tags on Tasks and Issues

- Tasks and Issues gain `tags` with the Note rules (Section 3.6): up to 20 tags; each trimmed, non-empty, lowercase, max 30 characters, deduplicated. Feedback has no tags.
- Tags are edited with the record's other details and follow its edit rules (Sections 3.3, 3.4, 11.20.2): on a Manager-assigned or checklist task, the creator (Manager) edits tags; the assignee does not. Tag changes are recorded in History (Section 11.20.5).
- **Suggestions:** while typing a tag on a Task, Issue, or Note, the field suggests tags the user has already used on records they can edit (prefix match, up to 10). New tags can still be typed.
- Task and Issue CSV exports add a `Tags` column (semicolon-separated), as Notes already do.

#### 12.2.2 Multi-Tag Filtering

- The Task Log, Board, Issue Log, and Notes list accept several tags in the **Tags** filter, with a **Match: Any / All** toggle (default **Any**). The V1 single `tag` filter on Notes becomes a one-tag case of this filter.
- Tag filters combine with the page's other filters (AND).

#### 12.2.3 Global Search

- **Entry point:** a search bar on every Dashboard (Recruit, Manager, Admin). Submitting it opens **Search results** (`/search?q=`), which has its own search bar for refining or starting a new search.
- **Coverage:** Task `title`, `description`, `tags`; Issue `title`, `description`, `resolution_notes`, `tags`; Feedback `subject`, `details`; Note `title`, `content`, `tags`. Comments are not searched.
- **Matching:** at least 2 characters after trimming; case-insensitive *contains* match on each field; whitespace-separated words must all match somewhere in the record. Implemented with portable SQL (`LOWER(...) LIKE`), with no search engine or database-specific full-text index, so it works on H2, PostgreSQL, and MariaDB.
- **Scope (Privacy Invariant, Section 2):** same as the list pages. Recruits find their own records, including drafts and private notes; Managers find published/shared records stamped with their `manager_id`; Admins find all published/shared records.
- **Results page:** results grouped by type (Tasks, Issues, Feedback, Notes) with a count per type, a **Type** filter, and paging (20 per page per type, newest `date` first). Each row shows the title or subject, status, date, the Recruit (Managers/Admins), and its tags; clicking opens the record's detail page. Manager/Admin results also offer the Recruit filter (and Admin the Department filter).
- **Empty / short query:** fewer than 2 characters shows a hint and runs no search; no matches shows *No results*.

#### 12.2.4 Dashboard Tag Cloud

- A **Tags** card on all three dashboards shows the **30 most used tags** across Tasks, Issues, and Notes visible to that dashboard, following the dashboard's Recruit and Department filters and the Privacy Invariant (not affected by the time-series date filter).
- Tag size reflects usage in **5 steps** (linear between the least and most used shown); ties break alphabetically. Each tag shows its count on hover and in its accessible label. No tags shows *No tags yet*.
- **Clicking a tag** opens Search results filtered by that tag (all types, within the user's scope), where the Type filter narrows to Tasks, Issues, or Notes.

#### 12.2.5 User Stories & Acceptance Criteria

- **US-71 (Tags on Tasks & Issues):** As a Recruit, I tag my tasks and issues like notes. *AC:* Note tag rules; edit rights follow the record's detail edit rules; history and CSV include tags; suggestions from my existing tags.
- **US-72 (Multi-Tag Filter):** I filter Tasks, Board, Issues, and Notes by several tags. *AC:* Any/All toggle (default Any); combines with other filters.
- **US-73 (Global Search):** I search all my visible records from the Dashboard. *AC:* Minimum 2 characters; grouped, paged results with Type filter; results page has its own search bar; never returns records outside my scope (drafts/private only to their author).
- **US-74 (Tag Cloud):** I see my most used tags on the Dashboard. *AC:* Top 30, 5 size steps, follows dashboard filters and scope; clicking a tag opens tag-filtered search results.

#### 12.2.6 Logical REST API Additions

- Task and Issue create/update DTOs gain `tags`; `GET /api/tags/suggest?prefix=` returns the caller's own tags.
- `GET /api/tasks`, `/api/tasks/board`, `/api/issues`, `/api/notes` accept `tags=a,b&tag_match=ANY|ALL` (Notes keep `tag=` as an alias for one tag).
- `GET /api/search?q=&type=&tags=&recruit_id=&department_id=&page=&size=` returns per-type counts and the requested page.
- `GET /api/dashboard/tags?` (same filters as the dashboard) returns `[{tag, count}]`, top 30.
- `400 SEARCH_QUERY_TOO_SHORT` when `q` is set but shorter than 2 characters after trimming.

#### 12.2.7 Out of Scope

Renaming or merging tags, an Admin tag catalog, saved searches, match highlighting inside text, searching comments, relevance ranking, and tags on Feedback.

### 12.3 Dashboard Analytics Charts (Refines Backlog D.16)

Adds distribution and time-series charts to all three dashboards, below the priority/severity pie charts (Section 11.18). Every chart follows the dashboard's Recruit and Department filters and the Privacy Invariant (Section 2): drafts and private notes are never counted. A **date-range filter** sits directly above the two time-series charts (**Task trend** and **Issue trend**) for all roles and affects **only** those two charts; everything above it (Admin System row, KPI counters, pie charts, checklist cards, tag cloud, Tasks by category, Overdue by days) is unaffected. Charts use the same library and styling as the existing pie charts, with the existing priority/severity colors where a series maps to them.

#### 12.3.1 Charts

| Chart | Type | Data |
|---|---|---|
| **Task trend** | Two lines per period | Published tasks created (by `created_at`) vs tasks that reached `COMPLETED` (by `completed_at`) per period. |
| **Issue trend** | Two lines per period, plus a figure | Issues published (`OPEN`) vs `RESOLVED` per period; **Average days to resolve** for issues resolved in the range (`resolved_at` − publish date). |
| **Tasks by category** | Horizontal bars | Published tasks per category: top 10 categories, the rest grouped as **Other**. A **View all categories** link opens the full breakdown (Section 12.3.4). |
| **Overdue by days** | Bars | Tasks overdue now (Section 11.20.6), grouped by days overdue (Section 12.3.3). |

#### 12.3.2 Periods (Velocity and Issue Trend)

- A **Day / Week / Month** selector at the top of each trend chart (default **Week**); the choice is remembered per user in the browser.
- All periods use `APP_BUSINESS_TIME_ZONE`. Weeks start on Monday (ISO 8601) and are labelled by their start date (*Week of 2 Mar*). Months are calendar months, labelled *Mar 2026*. Days are labelled *2 Mar*.
- **Range:** controlled by the time-series date filter directly above the two trend charts. Default is **rolling last 12 months**, with an **All time** option and custom **From / To** dates, each ending with the current, partial period. (Day/Week/Month granularities whose span exceeds the limits below are unavailable with a hint to narrow the date range.)
- **Partial periods:** a first or last period cut by the range (for example a month that starts mid-range or the current month) is drawn and marked *partial* in its label and tooltip, so it isn't read as a drop.
- **Limits:** at most 92 days, 104 weeks, or 60 months are drawn. A selection that exceeds its limit is unavailable in the selector, with a hint to narrow the date range. Periods with no data show 0.

#### 12.3.3 Overdue by Days

- **Days overdue** = today (business time zone) − `due_date`, for published tasks not `COMPLETED` (so a task due yesterday is 1 day overdue).
- **X-axis:** one bar per day from 1 to 14, then **15–30** and **31+**. **Y-axis:** task count. Bars with 0 are drawn empty so the axis stays fixed.
- The total equals the dashboard's existing **Overdue** count for the same filters. No overdue tasks shows *No overdue tasks*.

#### 12.3.4 Full Category Breakdown

- **View all categories** opens a full breakdown of every category with tasks in scope (including **Other**'s members), carrying the dashboard's filters. Proposed content: Category, Scope (Global / department), Total, To Do, In Progress, Blocked, Completed, and % completed, sortable. Whether this is a table on its own page or a dialog, and how it returns to the dashboard, is left to the UX design.

#### 12.3.5 Dates and Data

- Tasks gain `completed_at` and Issues gain `published_at` and `resolved_at` (timestamps set in the same transaction as the status change).
- **Backfill:** existing records take these from their History (Section 11.20.5) where it exists. Records without a history entry keep `NULL` and are left out of the trend charts, but still count in **Tasks by category** and **Overdue by days**.

#### 12.3.6 Accessibility

- Each chart has a **View as table** toggle showing the same numbers; tooltips show the period (or category / days) and count. No CSV export of chart data.

#### 12.3.7 User Stories & Acceptance Criteria

- **US-75 (Trend Charts):** I see task completion velocity and issue trends on my Dashboard. *AC:* Day/Week/Month selector; business time zone; partial periods marked; limits enforced; follows dashboard filters and scope; average days to resolve shown.
- **US-76 (Category Distribution):** I see tasks by category and can open the full breakdown. *AC:* Top 10 + Other on the dashboard; full breakdown lists every category with the dashboard's filters.
- **US-77 (Overdue by Days):** I see how overdue tasks are spread by days overdue. *AC:* Bars 1–14, 15–30, 31+; total equals the Overdue count.
- **US-78 (Chart Accessibility):** Each chart has a View-as-table toggle.

#### 12.3.8 Logical REST API Additions

- `GET /api/dashboard/trends?granularity=DAY|WEEK|MONTH&` (dashboard filters) returns task-completion and issue opened/resolved series plus average days to resolve; `400 TREND_RANGE_TOO_LARGE` beyond the limits.
- `GET /api/dashboard/categories?` (dashboard filters; `limit=10` for the card, no limit for the full breakdown) returns per-category status counts.
- `GET /api/dashboard/overdue-buckets?` (dashboard filters) returns the 16 bucket counts.

#### 12.3.9 Out of Scope

Hours trends (estimated vs logged), overdue trends over time, burndown, drill-down from a chart to its records, custom charts, and chart CSV export.

### 12.4 Additional Management Reports (Refines Backlog D.13)

#### 12.4.1 Common Rules

- **Reports page:** the Report Type picker (Section 5) gains four reports: **Recruit Progress Summary**, **Team / Manager Rollup**, **Open Blockers & High-Severity Issues**, and **Feedback Themes Summary**. Each shows an on-screen table preview and downloads as CSV (V1 CSV rules, US-28). The Recruit Progress Summary also has a graphical page with PDF export (Section 12.4.2).
- **Who:** Managers report on their assigned recruits; Admins on any recruit, with Department and Manager filters. Recruits get only the Recruit Progress Summary, for themselves.
- **Date range:** records whose `date` falls in the range; the default is all time. *Current-state* figures (open, blocked, overdue) are as of now.
- **Privacy Invariant (Section 2):** drafts and private notes are never included, including in a Recruit's own reports.
- **ADR-07:** the Recruit Progress Summary is the first report whose layout CSV cannot carry, so it is the only PDF report. All other reports stay CSV-only.

#### 12.4.2 Recruit Progress Summary

- **One recruit per report** (Recruit: self; Manager/Admin: pick a recruit).
- **Graphical page** (`/reports/progress/:recruitId?date_from=&date_to=`), opened from the Reports page or a recruit's name on the Team Rollup:
  1. **Header:** recruit, department, Manager, start date (when they became a Recruit), date range, and generated-at time.
  2. **Summary tiles:** task completion % (`COMPLETED` / published), Blocked, Overdue, estimated hours, logged hours.
  3. **Tasks by category** (bars) and **Tasks by priority** (pie, Section 11.18 styling).
  4. **Open issues by severity** (pie), **Issues by status** (pie), and **Resolved issues by resolution time** (pie with `< 1 day`, `1–3 days`, `4–7 days`, `8+ days` buckets and **average days to resolve** subtitle).
  5. **Feedback by type** (pie: Positive / Suggestion / Concern).
  6. **Checklist progress** (Section 12.1.7), one row per connected checklist.
- **Export PDF** produces the same layout and content as the page (via browser print, Section 12.4.9: A4 portrait, page breaks between sections, report header repeated on each page, charts as vector graphics with their numbers printed beside them). File name: `progress-<recruit-name>-<yyyy-mm-dd>.pdf`.
- **CSV** contains the same figures as labelled sections in one file (`section`, `label`, `value` columns).

#### 12.4.3 Team / Manager Rollup

- One row per recruit in scope: Recruit, Department, Manager, Start date, Tasks (published, completed, completion %, blocked, overdue), Estimated h, Logged h, Open High/Critical issues, Feedback (Positive / Suggestion / Concern), and Last activity date (latest `date` across the recruit's visible records).
- Sorted by Manager, then recruit name. Clicking a recruit in the preview opens their Progress Summary page.

#### 12.4.4 Open Blockers & High-Severity Issues

- One row per **open** (`OPEN` / `IN_PROGRESS`) issue that is `HIGH` or `CRITICAL`, **or** is linked to a `BLOCKED` task: Recruit, Manager, Issue title, Severity, Status, Days open (today − publish date, business time zone), and Blocked tasks (count and titles).
- Sorted by severity (Critical first), then days open (oldest first). The date range filters by issue `date`; the default all time keeps every open issue.

#### 12.4.5 Feedback Themes Summary

- **Cohort** = recruits grouped by **start month** (the month, in the business time zone, they became a Recruit), split by department.
- One row per cohort and department: Cohort, Department, Recruits, Positive / Suggestion / Concern counts and % of the row total, Open (`SUBMITTED`) and Closed (`CLOSED`).

#### 12.4.6 Data

- Users gain `recruit_since` (set when an Admin first gives the user the `RECRUIT` role; backfilled for existing Recruits from their profile `start_date`, otherwise the account's signup date, since no role-change history exists). It drives *Start date* and cohorts.

#### 12.4.7 User Stories & Acceptance Criteria

- **US-79 (Recruit Progress Summary):** As a Recruit, Manager, or Admin, I view one recruit's progress on a graphical page and export it as PDF or CSV. *AC:* Sections as listed; PDF matches the page layout and content; CSV has the same figures; scope and Privacy Invariant enforced.
- **US-80 (Team / Manager Rollup):** As a Manager or Admin, I compare my recruits in one table. *AC:* One row per recruit; CSV download; opens the recruit's Progress Summary.
- **US-81 (Open Blockers & High-Severity Issues):** As a Manager or Admin, I see open risks across my recruits. *AC:* Open High/Critical or blocking issues only; sorted by severity then age; blocked tasks listed.
- **US-82 (Feedback Themes Summary):** As a Manager or Admin, I see feedback themes by cohort. *AC:* Start-month cohorts by department; counts and percentages; open vs closed.

#### 12.4.8 Logical REST API Additions

- `GET /api/reports/recruit-progress/{recruitId}?date_from=&date_to=` returns the page's data; `GET /api/reports/export?type=RECRUIT_PROGRESS|TEAM_ROLLUP|OPEN_RISKS|FEEDBACK_THEMES&format=CSV&...` extends the V1 export endpoint (CSV only; the Recruit Progress Summary PDF is produced by browser print of the page, with no server endpoint).
- `GET /api/reports/{team-rollup|open-risks|feedback-themes}?` returns preview rows with the same filters (`recruit_id`, `manager_id`, `department_id`, dates).

#### 12.4.9 PDF Generation (Decision: Browser Print)

- **Export PDF** opens the browser's print dialog for the Progress Summary page (*Save as PDF* where the browser offers it); no PDF library or server-side rendering is added.
- A **print stylesheet** (`@media print`) prints **only the report content**: the app header, navigation bar/drawer, filters, buttons, and any banners or notifications are hidden. The report header (Section 12.4.2, item 1) is the only header, repeated on each page; the browser's own page headers/footers are suppressed where the browser allows (`@page` margins).
- The PDF therefore has the same layout and content as the page. Minor rendering differences between browsers are accepted.

#### 12.4.10 Out of Scope

PDF for the other three reports, scheduled or emailed reports, custom report builders, and charts inside CSV output.
