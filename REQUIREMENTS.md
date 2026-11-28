# Onboarding Diary Application — Requirements

> **Status:** Step 1 — Requirements (draft for review). No application code exists yet.
> **Next steps:** Step 2 — build the core application against this document. Step 3 — build two of the extensions in [§7](#7-suggested-extensions-for-step-3).

## Table of Contents

1. [System Overview & Architecture](#1-system-overview--architecture)
2. [User Stories & Acceptance Criteria](#2-user-stories--acceptance-criteria)
3. [Database Schema & Entities](#3-database-schema--entities)
4. [Validation & Security Rules](#4-validation--security-rules)
5. [REST API Specification](#5-rest-api-specification)
6. [UI Flows & Screen Map](#6-ui-flows--screen-map)
7. [Suggested Extensions (for Step 3)](#7-suggested-extensions-for-step-3)
8. [Non-Functional Requirements](#8-non-functional-requirements)
9. [Seed Demo Data](#9-seed-demo-data)
10. [Assumptions & Open Questions](#10-assumptions--open-questions)
11. [Glossary](#11-glossary)

---

## 1. System Overview & Architecture

### 1.1 Purpose

The **Onboarding Diary** is a web application in which new recruits keep a structured daily record of their onboarding:

- the **tasks** they worked on,
- the **issues** (blockers) they hit,
- the **feedback** they received,
- free-form **additional notes**.

Managers follow the progress of the recruits assigned to them and export date-range reports. Admins manage user accounts and the manager-to-recruit assignments.

### 1.2 Goals

| # | Goal | Measure of success |
|---|------|--------------------|
| G1 | Give recruits one place to log their onboarding | A recruit can log a task, issue, feedback note or general note in under 30 seconds. |
| G2 | Make blockers visible to managers early | Open HIGH/CRITICAL issues appear on the manager's team view without opening each recruit. |
| G3 | Produce shareable progress reports | Any permitted user can download a CSV or PDF for any date range in a few seconds. |
| G4 | Enforce strict data ownership | Automated tests prove that no role can read or change data outside its scope. |

### 1.3 Out of Scope (core release)

- Email/SMS notifications, SSO/OAuth2, multi-tenant organisations.
- File attachments on entries.
- Real-time collaboration (WebSockets).
- Native mobile apps (the responsive web UI covers mobile browsers).

### 1.4 Tech Stack

| Layer | Choice | Notes |
|-------|--------|-------|
| Language / runtime | Java 21 (LTS) | |
| Framework | Spring Boot 3.5.x | Built with the Maven wrapper (`./mvnw`). |
| Web | Spring Web MVC | REST JSON API under `/api/**`; static UI served from `src/main/resources/static`. |
| Security | Spring Security 6 | Session-based form login (JSON), BCrypt passwords, role-based method security (`@PreAuthorize`), CSRF protection. |
| Persistence | Spring Data JPA (Hibernate 6) | |
| Database | **H2, file-backed** (`jdbc:h2:file:./data/onboarding-diary`) | Data survives restarts. H2 is chosen over SQLite because it has first-class Spring Boot, Hibernate and Flyway support. |
| Schema migrations | Flyway | `spring.jpa.hibernate.ddl-auto=validate`; the schema is owned by migrations `V1__…sql`. |
| Validation | Jakarta Bean Validation (`spring-boot-starter-validation`) | |
| CSV | Apache Commons CSV | |
| PDF | OpenPDF (LGPL/MPL fork of iText 2) | Server-side generation, no headless browser needed. |
| Frontend | HTML5 + CSS3 + vanilla JavaScript (ES2022 modules), Bootstrap 5 for grid/layout and responsive utilities | Themed with the project design tokens (see [§6.1](#61-design-system)). No build step for the frontend. |
| Testing | JUnit 5, Spring Boot Test, MockMvc, `spring-security-test`, `@DataJpaTest` | |
| Code quality | Maven Surefire + JaCoCo (≥ 80 % line coverage on service/security packages) | |

### 1.5 High-Level Architecture

```mermaid
flowchart LR
    subgraph Browser
        UI["Static UI<br/>HTML/CSS/Vanilla JS + Bootstrap 5"]
    end

    subgraph SpringBoot["Spring Boot application (single JAR)"]
        SEC["Spring Security filter chain<br/>session auth · CSRF · role checks"]
        CTRL["REST controllers<br/>/api/**"]
        SVC["Service layer<br/>business rules · authorization (ownership/assignment)"]
        RPT["Report service<br/>CSV (Commons CSV) · PDF (OpenPDF)"]
        REPO["Spring Data JPA repositories"]
        SEED["Seed data loader<br/>(runs once when DB is empty)"]
    end

    DB[("H2 file database<br/>./data/onboarding-diary.mv.db")]

    UI -- "fetch() JSON + CSRF header" --> SEC --> CTRL --> SVC --> REPO --> DB
    SVC --> RPT
    SEED --> REPO
```

**Layering rules**

- **Controllers** are thin: map DTOs, validate input with `@Valid`, delegate to services. They never return JPA entities.
- **Services** hold all business and authorization rules (ownership, assignment). Every read/write of a recruit's data goes through a single `AccessPolicy` component, so the rules live in one place and are easy to test.
- **Repositories** are Spring Data interfaces only; custom queries use JPQL with named parameters.
- **DTOs** are Java `record`s (`TaskRequest`, `TaskResponse`, …).
- **Errors** are mapped to a single JSON error shape by a `@RestControllerAdvice` ([§5.2](#52-conventions)).

**Proposed package layout** (`com.codev.onboardingdiary`)

```
config/        SecurityConfig, WebConfig, SeedDataLoader
security/      AppUserDetailsService, AccessPolicy, CurrentUser
user/          User, Role, UserRepository, UserService, UserController, AdminUserController, dto/
task/          Task, TaskStatus, TaskPriority, TaskRepository, TaskService, TaskController, dto/
issue/         Issue, IssueCategory, IssueSeverity, IssueStatus, …
feedback/      FeedbackNote, FeedbackSource, FeedbackSentiment, …
note/          GeneralNote, …
dashboard/     DashboardService, DashboardController, dto/
report/        ReportService, CsvReportWriter, PdfReportWriter, ReportController
common/        ApiError, GlobalExceptionHandler, PageResponse, DateRange, TagUtils
```

### 1.6 Role Model

| Role | Who | Summary of capabilities |
|------|-----|-------------------------|
| `NEW_RECRUIT` | A person in their onboarding period | Full CRUD on **their own** tasks, issues, feedback notes and general notes; own dashboard; own reports; edit own profile. |
| `MANAGER` | A people manager / onboarding buddy | **Read-only** view of the diaries of the recruits **assigned to them**; can **add feedback notes** for those recruits (and edit/delete only the notes they wrote); team dashboard; reports for assigned recruits (individual and team). |
| `ADMIN` | HR / platform administrator | Manage all users (create, edit, change role, enable/disable, reset password, delete when safe); assign and reassign recruits to managers; read-only access to all diaries; reports for any recruit; system dashboard. |

Each user has **exactly one** role. Roles are not hierarchical in code: an `ADMIN` is not automatically a `MANAGER` (they do not appear in manager pick-lists unless their role is `MANAGER`).

### 1.7 Manager-to-Recruit Assignment

```mermaid
erDiagram
    USERS ||--o{ USERS : "manages (manager_id)"
```

- The relationship is **one manager → many recruits**, stored as a nullable self-referencing foreign key `users.manager_id`.
- `manager_id` may be set **only** on users with role `NEW_RECRUIT`, and must reference an **enabled** user whose role is `MANAGER`.
- A recruit may be **unassigned** (`manager_id IS NULL`), e.g. just after self-signup. Unassigned recruits are listed on the Admin dashboard.
- Only an `ADMIN` can assign, reassign or unassign a recruit.
- When a recruit is reassigned, the **new** manager immediately gains access to the **whole** history, and the old manager immediately loses access. Feedback notes written by the old manager remain on the recruit's diary (authorship is preserved).
- A manager **cannot be demoted, disabled or deleted** while recruits are still assigned to them (`409 Conflict`). The admin must reassign those recruits first.
- If a recruit's role is changed away from `NEW_RECRUIT`, `manager_id` is cleared automatically.

---

## 2. User Stories & Acceptance Criteria

Story IDs: `R-` New Recruit, `M-` Manager, `A-` Admin. Acceptance criteria (AC) are written so they can be turned directly into tests. Unless stated otherwise, every AC implies the validation and authorization rules in [§4](#4-validation--security-rules).

### 2.1 New Recruit

#### Auth & Profile

**R-1 Sign up** — *As a prospective recruit, I want to create an account so that I can start my diary.*
- AC1: The signup form asks for full name, username, email, password, password confirmation and (optional) start date, job title and department.
- AC2: A successful signup creates an enabled user with role `NEW_RECRUIT` and no manager, signs the user in, and redirects to the Recruit Dashboard.
- AC3: Duplicate username or email (case-insensitive) is rejected with `409` and a field-level message.
- AC4: Signup can never create a `MANAGER` or `ADMIN`; any `role` field in the request is ignored.
- AC5: Self-signup can be switched off with `app.signup.enabled=false` (endpoint then returns `403`).

**R-2 Log in / log out** — *As a recruit, I want to log in and out securely.*
- AC1: Login with username **or** email plus password. Wrong credentials return `401` with a generic message ("Invalid username or password") that does not reveal which part was wrong.
- AC2: Disabled accounts cannot log in (`401`, message "Account is disabled").
- AC3: After login the user lands on the dashboard for their role.
- AC4: Logout invalidates the session and redirects to the login page; the back button does not show protected data.
- AC5: Sessions expire after 30 minutes of inactivity.

**R-3 View & edit profile** — *As a recruit, I want to keep my profile up to date.*
- AC1: I can view my full name, username, email, role, job title, department, start date and assigned manager's name.
- AC2: I can edit full name, email, job title and department. I **cannot** change username, role, start date or manager (those are admin-managed).
- AC3: I can change my password by supplying the current password; a wrong current password returns `400`.

#### Task Log

**R-4 Log a task** — *As a recruit, I want to record what I worked on so that I can track progress.*
- AC1: Fields: title (required), description, task date (required, defaults to today), status (default `PLANNED`), priority (default `MEDIUM`), time spent in minutes, tags.
- AC2: On save the task appears at the top of the Task Log (sorted by task date desc, then created time desc) and on the dashboard.
- AC3: When status is set to `COMPLETED`, `completed_at` is recorded; moving away from `COMPLETED` clears it.

**R-5 View, filter and search tasks** — *As a recruit, I want to find past tasks quickly.*
- AC1: The list is paginated (20 per page by default).
- AC2: Filters: date range (from/to), status, priority, tag, free-text (title/description contains, case-insensitive). Filters combine with AND.
- AC3: An empty result shows an empty-state message with a "Log a task" button.

**R-6 Edit or delete a task** — *As a recruit, I want to correct mistakes.*
- AC1: I can edit every field of my own tasks.
- AC2: Delete asks for confirmation and then hard-deletes the task (`204`).
- AC3: Attempting to edit/delete another user's task returns `403`; a non-existent id returns `404`.

#### Issue Log

**R-7 Log an issue** — *As a recruit, I want to record blockers so that my manager can help.*
- AC1: Fields: title (required), description, issue date (required, defaults to today), category (required), severity (default `MEDIUM`), status (default `OPEN`), tags.
- AC2: New issues are created with status `OPEN` or `IN_PROGRESS` only.

**R-8 Track and resolve an issue** — *As a recruit, I want to update an issue as it progresses.*
- AC1: I can change status through `OPEN → IN_PROGRESS → RESOLVED`, and reopen (`RESOLVED → OPEN`).
- AC2: Setting status to `RESOLVED` requires a resolution text; `resolved_at` is set automatically. Reopening clears `resolved_at` but keeps the last resolution text.
- AC3: The Issue Log can be filtered by date range, status, severity, category, tag and free text. Open issues can be shown first ("Open first" toggle, on by default).

**R-9 Edit or delete an issue** — same rules as R-6.

#### Feedback Notes

**R-10 Record feedback I received** — *As a recruit, I want to capture feedback so that I can reflect and improve.*
- AC1: Fields: feedback date (required, defaults to today), source (required: `MANAGER`, `PEER`, `MENTOR`, `SELF_REFLECTION`, `OTHER`), given-by name (optional free text, e.g. "Code review from Sam"), sentiment (required: `POSITIVE`, `NEUTRAL`, `CONSTRUCTIVE`), content (required), tags.
- AC2: The note's author is me (`author_id` = my user id).

**R-11 See all feedback on my diary** — *As a recruit, I want to see feedback my manager wrote for me alongside my own notes.*
- AC1: The Feedback view lists notes authored by me **and** notes authored by any manager about me, with a badge "From manager: \<name\>" on manager-authored notes.
- AC2: I can edit/delete only notes **I** authored. Manager-authored notes are read-only for me (edit/delete buttons are hidden; the API returns `403`).

#### Additional (General) Notes

**R-12 Keep free-form notes** — *As a recruit, I want a scratchpad for things that are not tasks, issues or feedback (e.g. useful links, acronyms, people to meet).*
- AC1: Fields: title (required), content (required, plain text with line breaks preserved), note date (required, defaults to today), pinned (boolean), tags.
- AC2: Pinned notes are always listed first, then by note date desc.
- AC3: Full CRUD on my own notes; filters by date range, tag and free text.

#### Dashboard

**R-13 Recruit dashboard** — *As a recruit, I want an at-a-glance summary of my onboarding.*
- AC1: Shows: "Day N of onboarding" (days since start date, hidden if no start date), assigned manager's name (or "Not yet assigned").
- AC2: Summary cards: tasks completed this week (Mon–Sun), tasks in progress, open issues (with count of HIGH/CRITICAL), feedback notes in the last 30 days.
- AC3: "Recent activity": the 10 most recent entries across all four categories, each with type icon, title/excerpt, date and a link.
- AC4: Quick-add buttons for Task, Issue, Feedback and Note open the respective create form.
- AC5: Dashboard data comes from one call (`GET /api/dashboard`) and loads in < 500 ms with seed data.

#### Reports

**R-14 Export my diary** — *As a recruit, I want to export my diary for a date range so that I can share it in my review.*
- AC1: The Export modal asks for from-date, to-date (both required, from ≤ to, range ≤ 366 days), format (`CSV` or `PDF`), and sections (Tasks, Issues, Feedback, Notes — all selected by default; at least one required).
- AC2: Quick-pick ranges: "Last 7 days", "Last 30 days", "Since start date", "This month".
- AC3: The file downloads with name `onboarding-diary_<username>_<from>_<to>.<csv|pdf>`.
- AC4: Entries are included when their entry date (task date, issue date, feedback date, note date) falls within `[from, to]` inclusive.
- AC5: An empty range still produces a valid file (CSV with header row only; PDF with "No entries in this period").

### 2.2 Manager

#### Auth & Profile

**M-1 Log in / out, view & edit profile** — same as R-2 and R-3 (managers cannot sign up; accounts are created by an admin).

#### Team View

**M-2 See my team** — *As a manager, I want to see all my assigned recruits in one view.*
- AC1: The Team View lists only recruits whose `manager_id` is me.
- AC2: Columns: name, job title, start date / day N, tasks completed (last 7 days), open issues, open HIGH/CRITICAL issues (highlighted), last activity date (most recent entry of any type), actions (View diary, Export).
- AC3: Sortable by any column; default sort by open HIGH/CRITICAL issues desc, then name.
- AC4: If I have no recruits, an empty state explains that an admin assigns recruits.

**M-3 View a recruit's diary** — *As a manager, I want to read a recruit's tasks, issues, feedback and notes.*
- AC1: Opening a recruit shows a header (name, title, start date, day N) and tabs: Overview, Tasks, Issues, Feedback, Notes — with the same filters as the recruit's own views.
- AC2: Tasks, Issues and Notes are **read-only** (no create/edit/delete controls; API returns `403` on writes).
- AC3: Requesting any data of a recruit not assigned to me returns `403`, including direct URL / API access.

#### Feedback Notes

**M-4 Give feedback to a recruit** — *As a manager, I want to write feedback on a recruit's diary.*
- AC1: On the recruit's Feedback tab I can add a note. `source` is fixed to `MANAGER`, `author_id` = me, `recruit_id` = that recruit.
- AC2: I can edit/delete only feedback notes I authored, and only while the recruit is still assigned to me.
- AC3: I cannot edit or delete feedback the recruit wrote.

#### Dashboard

**M-5 Manager dashboard** — *As a manager, I want a summary of my team's health.*
- AC1: Summary cards: number of recruits, total open issues, open HIGH/CRITICAL issues, tasks completed by the team this week.
- AC2: "Needs attention" list: recruits with any open CRITICAL/HIGH issue, or with no activity for ≥ 3 working days.
- AC3: "Recent team activity": the 15 most recent entries across all assigned recruits.

#### Reports

**M-6 Export an individual recruit's report** — same as R-14, for any recruit assigned to me. Requests for other recruits return `403`.

**M-7 Export a team report** — *As a manager, I want one report covering all my recruits.*
- AC1: The Export modal on the Team View offers "Whole team" (default) or a multi-select of my recruits.
- AC2: CSV: one file, one row per entry, with `recruit_username` and `recruit_name` columns.
- AC3: PDF: a cover summary table (per-recruit counts), then one section per recruit.
- AC4: File name: `team-report_<manager-username>_<from>_<to>.<csv|pdf>`.

### 2.3 Admin

#### Auth & Profile

**A-1 Log in / out, view & edit profile** — same as R-2 and R-3.

#### User Management

**A-2 List and search users** — *As an admin, I want to see all users.*
- AC1: Paginated table: name, username, email, role, manager (for recruits), status (Enabled/Disabled), created date.
- AC2: Filters: role, status, "unassigned recruits only", free-text search on name/username/email.

**A-3 Create a user** — *As an admin, I want to create accounts of any role.*
- AC1: Fields: full name, username, email, role, initial password, start date, job title, department, manager (shown only when role = `NEW_RECRUIT`).
- AC2: Duplicates → `409`. Invalid manager (not a `MANAGER`, disabled, or not found) → `400`.

**A-4 Edit a user** — *As an admin, I want to change user details.*
- AC1: Admin can edit all profile fields, role and start date.
- AC2: Role-change rules from [§1.7](#17-manager-to-recruit-assignment) apply (cannot demote a manager who still has recruits → `409`; changing a recruit's role clears `manager_id`).
- AC3: An admin cannot change their own role or disable themselves (`400`), so the system always has at least one enabled admin.

**A-5 Assign / reassign / unassign a recruit** — *As an admin, I want to link recruits to managers.*
- AC1: From the user list or edit page, choose a manager from a list of enabled `MANAGER` users, or "Unassigned".
- AC2: The change is effective immediately for access control (next request).
- AC3: Assigning a manager to a non-recruit returns `400`.

**A-6 Enable / disable a user** — *As an admin, I want to block access without losing data.*
- AC1: Disabled users cannot log in; their active sessions are invalidated on next request.
- AC2: A disabled recruit's diary stays visible to their manager and admins.
- AC3: A manager with assigned recruits cannot be disabled (`409`).

**A-7 Reset a user's password** — *As an admin, I want to help users who are locked out.*
- AC1: Admin sets a new password satisfying the password policy. The admin never sees existing passwords.

**A-8 Delete a user** — *As an admin, I want to remove accounts created by mistake.*
- AC1: Only allowed when the user owns no diary entries, authored no feedback notes and manages no recruits; otherwise `409` with a message suggesting "Disable instead".
- AC2: An admin cannot delete themselves (`400`).

#### Oversight

**A-9 View any recruit's diary (read-only)** — same as M-3 but for any recruit; admins cannot create, edit or delete diary entries.

**A-10 Admin dashboard** — *As an admin, I want an overview of the system.*
- AC1: Cards: users by role, disabled users, unassigned recruits (clickable → filtered user list), entries created in the last 7 days.
- AC2: "Manager load" table: each manager with number of assigned recruits.

**A-11 Export reports for any recruit or manager's team** — same as M-6 / M-7 for any recruit or any manager.

---

## 3. Database Schema & Entities

### 3.1 Conventions

- Table and column names are `snake_case`; primary keys are `id BIGINT` auto-generated (`GENERATED BY DEFAULT AS IDENTITY`).
- Every table has `created_at` and `updated_at` (`TIMESTAMP WITH TIME ZONE`, set by JPA auditing, stored in UTC) and `version INT` for optimistic locking (`@Version`; a stale update returns `409`).
- Enums are stored as `VARCHAR` (`@Enumerated(EnumType.STRING)`) with a `CHECK` constraint listing the allowed values.
- Entry dates (`task_date`, `issue_date`, …) are `DATE` (no time); timestamps are `TIMESTAMP WITH TIME ZONE`.
- Tags (core release) are stored in a `tags VARCHAR(330)` column as a normalised, comma-separated, lower-case list (e.g. `onboarding,java,setup`). Extension E1 ([§7](#e1-global-cross-category-search--tag-filtering)) promotes them to a proper table.
- Schema is created by Flyway migration `V1__init_schema.sql`; seed data is inserted by the application on first start ([§9](#9-seed-demo-data)).

### 3.2 Entity-Relationship Diagram

```mermaid
erDiagram
    USERS ||--o{ USERS : "manager_id (manages)"
    USERS ||--o{ TASKS : "recruit_id (owns)"
    USERS ||--o{ ISSUES : "recruit_id (owns)"
    USERS ||--o{ FEEDBACK_NOTES : "recruit_id (about)"
    USERS ||--o{ FEEDBACK_NOTES : "author_id (wrote)"
    USERS ||--o{ GENERAL_NOTES : "recruit_id (owns)"

    USERS {
        BIGINT id PK
        VARCHAR username UK
        VARCHAR email UK
        VARCHAR password_hash
        VARCHAR full_name
        VARCHAR role
        BIGINT manager_id FK
        VARCHAR job_title
        VARCHAR department
        DATE start_date
        BOOLEAN enabled
    }
    TASKS {
        BIGINT id PK
        BIGINT recruit_id FK
        VARCHAR title
        VARCHAR description
        DATE task_date
        VARCHAR status
        VARCHAR priority
        INT time_spent_minutes
        TIMESTAMP completed_at
        VARCHAR tags
    }
    ISSUES {
        BIGINT id PK
        BIGINT recruit_id FK
        VARCHAR title
        VARCHAR description
        DATE issue_date
        VARCHAR category
        VARCHAR severity
        VARCHAR status
        VARCHAR resolution
        TIMESTAMP resolved_at
        VARCHAR tags
    }
    FEEDBACK_NOTES {
        BIGINT id PK
        BIGINT recruit_id FK
        BIGINT author_id FK
        DATE feedback_date
        VARCHAR source
        VARCHAR given_by
        VARCHAR sentiment
        VARCHAR content
        VARCHAR tags
    }
    GENERAL_NOTES {
        BIGINT id PK
        BIGINT recruit_id FK
        VARCHAR title
        VARCHAR content
        DATE note_date
        BOOLEAN pinned
        VARCHAR tags
    }
```

### 3.3 Enums

| Enum | Values | Default |
|------|--------|---------|
| `Role` | `NEW_RECRUIT`, `MANAGER`, `ADMIN` | `NEW_RECRUIT` (signup) |
| `TaskStatus` | `PLANNED`, `IN_PROGRESS`, `COMPLETED`, `BLOCKED` | `PLANNED` |
| `TaskPriority` | `LOW`, `MEDIUM`, `HIGH` | `MEDIUM` |
| `IssueCategory` | `ACCESS`, `TOOLING`, `ENVIRONMENT`, `KNOWLEDGE_GAP`, `PROCESS`, `PEOPLE`, `OTHER` | — (required) |
| `IssueSeverity` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` | `MEDIUM` |
| `IssueStatus` | `OPEN`, `IN_PROGRESS`, `RESOLVED` | `OPEN` |
| `FeedbackSource` | `MANAGER`, `PEER`, `MENTOR`, `SELF_REFLECTION`, `OTHER` | — (required; forced to `MANAGER` when author is a manager) |
| `FeedbackSentiment` | `POSITIVE`, `NEUTRAL`, `CONSTRUCTIVE` | `NEUTRAL` |

### 3.4 Tables

#### `users`

| Column | Type | Null | Constraints / Notes |
|--------|------|------|---------------------|
| `id` | BIGINT | NO | PK, identity |
| `username` | VARCHAR(50) | NO | Unique (case-insensitive, stored lower-case); `^[a-z0-9._-]{3,50}$` |
| `email` | VARCHAR(254) | NO | Unique (case-insensitive, stored lower-case) |
| `password_hash` | VARCHAR(100) | NO | BCrypt (strength 10) |
| `full_name` | VARCHAR(100) | NO | |
| `role` | VARCHAR(20) | NO | `CHECK (role IN ('NEW_RECRUIT','MANAGER','ADMIN'))` |
| `manager_id` | BIGINT | YES | FK → `users(id)` `ON DELETE RESTRICT`; only for `NEW_RECRUIT` (enforced in service + `CHECK (manager_id IS NULL OR role = 'NEW_RECRUIT')`) |
| `job_title` | VARCHAR(100) | YES | |
| `department` | VARCHAR(100) | YES | |
| `start_date` | DATE | YES | Onboarding start date |
| `enabled` | BOOLEAN | NO | Default `TRUE` |
| `last_login_at` | TIMESTAMP WITH TIME ZONE | YES | Updated on successful login |
| `created_at`, `updated_at` | TIMESTAMP WITH TIME ZONE | NO | |
| `version` | INT | NO | Optimistic lock |

#### `tasks`

| Column | Type | Null | Constraints / Notes |
|--------|------|------|---------------------|
| `id` | BIGINT | NO | PK |
| `recruit_id` | BIGINT | NO | FK → `users(id)` `ON DELETE RESTRICT` |
| `title` | VARCHAR(150) | NO | |
| `description` | VARCHAR(4000) | YES | |
| `task_date` | DATE | NO | |
| `status` | VARCHAR(20) | NO | `TaskStatus` |
| `priority` | VARCHAR(10) | NO | `TaskPriority` |
| `time_spent_minutes` | INT | YES | `CHECK (time_spent_minutes BETWEEN 0 AND 1440)` |
| `completed_at` | TIMESTAMP WITH TIME ZONE | YES | Set when status → `COMPLETED` |
| `tags` | VARCHAR(330) | YES | Normalised CSV of tags |
| `created_at`, `updated_at`, `version` | | NO | |

#### `issues`

| Column | Type | Null | Constraints / Notes |
|--------|------|------|---------------------|
| `id` | BIGINT | NO | PK |
| `recruit_id` | BIGINT | NO | FK → `users(id)` |
| `title` | VARCHAR(150) | NO | |
| `description` | VARCHAR(4000) | YES | |
| `issue_date` | DATE | NO | Date the issue was encountered |
| `category` | VARCHAR(20) | NO | `IssueCategory` |
| `severity` | VARCHAR(10) | NO | `IssueSeverity` |
| `status` | VARCHAR(20) | NO | `IssueStatus` |
| `resolution` | VARCHAR(2000) | YES | Required when `status = 'RESOLVED'` (service + `CHECK`) |
| `resolved_at` | TIMESTAMP WITH TIME ZONE | YES | Set when status → `RESOLVED` |
| `tags` | VARCHAR(330) | YES | |
| `created_at`, `updated_at`, `version` | | NO | |

#### `feedback_notes`

| Column | Type | Null | Constraints / Notes |
|--------|------|------|---------------------|
| `id` | BIGINT | NO | PK |
| `recruit_id` | BIGINT | NO | FK → `users(id)`; the recruit the feedback is about |
| `author_id` | BIGINT | NO | FK → `users(id)`; the recruit themselves or a manager |
| `feedback_date` | DATE | NO | |
| `source` | VARCHAR(20) | NO | `FeedbackSource` |
| `given_by` | VARCHAR(100) | YES | Free-text name of the person who gave the feedback |
| `sentiment` | VARCHAR(15) | NO | `FeedbackSentiment` |
| `content` | VARCHAR(4000) | NO | |
| `tags` | VARCHAR(330) | YES | |
| `created_at`, `updated_at`, `version` | | NO | |

#### `general_notes`

| Column | Type | Null | Constraints / Notes |
|--------|------|------|---------------------|
| `id` | BIGINT | NO | PK |
| `recruit_id` | BIGINT | NO | FK → `users(id)` |
| `title` | VARCHAR(150) | NO | |
| `content` | VARCHAR(10000) | NO | Plain text; rendered with line breaks, never as HTML |
| `note_date` | DATE | NO | |
| `pinned` | BOOLEAN | NO | Default `FALSE` |
| `tags` | VARCHAR(330) | YES | |
| `created_at`, `updated_at`, `version` | | NO | |

### 3.5 Indexes

| Table | Index | Columns | Purpose |
|-------|-------|---------|---------|
| `users` | `ux_users_username` (unique) | `username` | Login, uniqueness |
| `users` | `ux_users_email` (unique) | `email` | Login by email, uniqueness |
| `users` | `ix_users_manager` | `manager_id` | Team lookups / access checks |
| `users` | `ix_users_role_enabled` | `role, enabled` | Admin filters, manager pick-list |
| `tasks` | `ix_tasks_recruit_date` | `recruit_id, task_date DESC` | Task list, date-range reports |
| `tasks` | `ix_tasks_recruit_status` | `recruit_id, status` | Dashboard counts |
| `issues` | `ix_issues_recruit_date` | `recruit_id, issue_date DESC` | Issue list, reports |
| `issues` | `ix_issues_recruit_status_severity` | `recruit_id, status, severity` | Open/critical counts |
| `feedback_notes` | `ix_feedback_recruit_date` | `recruit_id, feedback_date DESC` | Feedback list, reports |
| `feedback_notes` | `ix_feedback_author` | `author_id` | Ownership checks, delete-user safety check |
| `general_notes` | `ix_notes_recruit_pinned_date` | `recruit_id, pinned DESC, note_date DESC` | Notes list ordering |

### 3.6 Deletion & Integrity Rules

- All FKs to `users` are `ON DELETE RESTRICT`; user deletion is only possible when no rows reference the user (A-8).
- Diary entries are hard-deleted by their owner (no soft delete in core).
- `ON DELETE CASCADE` is deliberately **not** used, to avoid accidental loss of diary history.

---

## 4. Validation & Security Rules

### 4.1 Field Validation

All validation is enforced **server-side** (Bean Validation + service rules) and mirrored client-side for fast feedback. Strings are trimmed before validation; a string that is empty after trimming counts as missing.

#### Users / Auth

| Field | Rules |
|-------|-------|
| `username` | Required; 3–50 chars; `^[a-zA-Z0-9._-]+$`; stored lower-case; unique (case-insensitive). Immutable after creation (admin can change). |
| `email` | Required; valid email (`@Email`); ≤ 254 chars; stored lower-case; unique. |
| `fullName` | Required; 1–100 chars. |
| `password` | Required on create/reset; 8–72 chars (BCrypt limit); at least one letter and one digit; must not equal the username. |
| `confirmPassword` | Must equal `password` (signup and password change). |
| `role` | Admin endpoints only; one of `NEW_RECRUIT`, `MANAGER`, `ADMIN`. |
| `managerId` | Optional; must reference an enabled `MANAGER`; only allowed when role = `NEW_RECRUIT`. |
| `jobTitle`, `department` | Optional; ≤ 100 chars. |
| `startDate` | Optional; ISO date (`yyyy-MM-dd`); not more than 1 year in the past or 1 year in the future. |

#### Diary Entries

| Entity | Field | Rules |
|--------|-------|-------|
| Task | `title` | Required; 1–150 chars |
| | `description` | Optional; ≤ 4000 chars |
| | `taskDate` | Required; ISO date; not more than **30 days in the future** (planning ahead is allowed) |
| | `status` | Valid `TaskStatus` |
| | `priority` | Valid `TaskPriority` |
| | `timeSpentMinutes` | Optional; integer 0–1440 |
| Issue | `title` | Required; 1–150 chars |
| | `description` | Optional; ≤ 4000 chars |
| | `issueDate` | Required; **not in the future** |
| | `category` | Required; valid `IssueCategory` |
| | `severity` | Valid `IssueSeverity` |
| | `status` | Valid `IssueStatus`; on create only `OPEN` or `IN_PROGRESS` |
| | `resolution` | ≤ 2000 chars; **required** when `status = RESOLVED` |
| Feedback | `feedbackDate` | Required; not in the future |
| | `source` | Required for recruits; valid `FeedbackSource`; ignored (forced to `MANAGER`) for managers |
| | `givenBy` | Optional; ≤ 100 chars |
| | `sentiment` | Valid `FeedbackSentiment` |
| | `content` | Required; 1–4000 chars |
| General note | `title` | Required; 1–150 chars |
| | `content` | Required; 1–10000 chars |
| | `noteDate` | Required; not in the future |
| | `pinned` | Boolean |
| All entries | `tags` | Optional array of ≤ 10 tags; each 1–30 chars, `^[a-z0-9][a-z0-9-]*$` after lower-casing; duplicates removed |

**Date rules (general)**

- "Today" is computed in the server's configured zone `app.timezone` (default `Asia/Kolkata`).
- Unknown enum values or malformed dates produce `400` with a field error (not `500`).
- Unknown JSON properties are ignored; read-only properties (`id`, `recruitId`, `authorId`, `createdAt`, `completedAt`, `resolvedAt`) sent by the client are ignored.

#### Query / Report Parameters

| Parameter | Rules |
|-----------|-------|
| `from`, `to` (lists) | Optional ISO dates; if both present, `from ≤ to`. |
| `from`, `to` (reports) | **Required**; `from ≤ to`; range ≤ 366 days; `to` not more than 30 days in the future. |
| `format` | `csv` or `pdf` (case-insensitive). |
| `sections` | Comma-separated subset of `tasks,issues,feedback,notes`; default all; at least one. |
| `page` | ≥ 0 (default 0). |
| `size` | 1–100 (default 20). |
| `sort` | Whitelisted property per resource (e.g. `taskDate,desc`); anything else → `400`. |
| `q` | Optional free text; ≤ 100 chars. |

### 4.2 Authentication

- Spring Security **session-based** authentication. `POST /api/auth/login` accepts JSON and returns the current user; the session cookie (`JSESSIONID`) is `HttpOnly`, `SameSite=Lax` and `Secure` when served over HTTPS.
- Passwords hashed with **BCrypt** (`DelegatingPasswordEncoder`, default `bcrypt`).
- Session fixation protection: new session id on login. Idle timeout 30 minutes.
- Unauthenticated requests to `/api/**` return `401` JSON (no redirect). Unauthenticated requests to UI pages redirect to `/login.html`.
- Login throttling is keyed on the **(username, client IP)** pair, not the username alone, so strangers cannot lock a legitimate user out: after 5 consecutive failures for a pair, further attempts from that IP for that username are rejected for 5 minutes (`429`). A coarser per-IP limit (30 failures / 15 min across all usernames) slows credential stuffing. A successful login resets the pair's counter. Counters are kept in memory. Accounts are never locked by failed logins; only an admin can disable one.

### 4.3 Authorization Matrix

Legend: **C** create · **R** read · **U** update · **D** delete · — no access.

| Resource | `NEW_RECRUIT` | `MANAGER` | `ADMIN` |
|----------|---------------|-----------|---------|
| Own profile | R U | R U | R U |
| Other users' accounts | — | R (name/title only, of assigned recruits) | C R U D |
| Manager assignment | R (own) | R (own team) | C R U D |
| Tasks | C R U D **own** | R **assigned recruits** | R **all** |
| Issues | C R U D **own** | R **assigned recruits** | R **all** |
| General notes | C R U D **own** | R **assigned recruits** | R **all** |
| Feedback notes | C on own diary; R all on own diary; U D only notes **they authored** | C R on **assigned recruits**; U D only notes **they authored** about a currently-assigned recruit | R **all** |
| Dashboard | Own | Team | System |
| Reports (individual) | Own | Assigned recruits | Any recruit |
| Reports (team) | — | Own team | Any manager's team |

### 4.4 Authorization Rules (enforced in the service layer)

1. **URL-level role checks** in `SecurityConfig`: `/api/admin/**` → `ADMIN`; `/api/manager/**` → `MANAGER`; `/api/auth/signup`, `/api/auth/login` → anonymous; everything else under `/api/**` → authenticated.
2. **Object-level checks** in `AccessPolicy` for every operation on a diary entry or recruit:
   - `canRead(recruitId)`: caller is that recruit, **or** caller is `MANAGER` and `recruit.manager_id = caller.id`, **or** caller is `ADMIN`.
   - `canWriteEntry(entry)`: caller is `NEW_RECRUIT` and `entry.recruit_id = caller.id`.
   - `canCreateFeedback(recruitId)`: caller is that recruit, **or** caller is the recruit's assigned manager.
   - `canModifyFeedback(note)`: `note.author_id = caller.id` **and** `canCreateFeedback(note.recruit_id)`.
3. **Ownership is derived from the session, never from the request.** On create, `recruit_id` is the caller's id (recruits) or the path parameter checked by `AccessPolicy` (managers adding feedback). `author_id` is always the caller.
4. **404 vs 403:** if the id does not exist → `404`; if it exists but the caller is not allowed → `403`. *(Trade-off noted: this reveals that an id exists; acceptable for an internal tool and requested explicitly.)*
5. **List endpoints are always scoped**: a recruit's `GET /api/tasks` returns only their own; a manager or admin must pass `recruitId`, which is checked with `canRead`. A manager passing a non-assigned `recruitId` gets `403`, never an empty list.
6. **Admin self-protection**: an admin cannot demote, disable or delete themselves; the last enabled admin can never be removed.
7. **Mass-assignment protection**: request DTOs only contain user-editable fields (e.g. the profile DTO has no `role`/`managerId`).

### 4.5 Web Security Hardening

| Concern | Measure |
|---------|---------|
| CSRF | Enabled. `CookieCsrfTokenRepository.withHttpOnlyFalse()`; the JS client sends `X-XSRF-TOKEN` on every state-changing request. |
| XSS | All user content is inserted into the DOM with `textContent` (never `innerHTML`). Content-Security-Policy: `default-src 'self'; script-src 'self' cdn.jsdelivr.net; style-src 'self' cdn.jsdelivr.net fonts.googleapis.com; font-src fonts.gstatic.com`. PDF/CSV writers escape content. |
| CSV injection | Cells starting with `=`, `+`, `-`, `@`, tab or CR are prefixed with `'` in CSV exports. |
| Clickjacking | `X-Frame-Options: DENY`. |
| Headers | `X-Content-Type-Options: nosniff`, `Referrer-Policy: same-origin`. |
| Error leakage | No stack traces in responses; `server.error.include-stacktrace=never`. |
| H2 console | Disabled by default; enabled only with the `dev` profile and bound to localhost. |
| Secrets | Demo passwords documented only in README/seed loader; no secrets in source. DB file excluded from git (`/data/` in `.gitignore`). |
| SQL injection | Spring Data / JPQL with bound parameters only; no string-concatenated queries. |

---

## 5. REST API Specification

### 5.1 Base

- Base path: `/api`. All request/response bodies are `application/json; charset=UTF-8` except report downloads.
- Dates: ISO-8601 `yyyy-MM-dd`; timestamps: ISO-8601 UTC (`2026-11-28T09:30:00Z`).
- Authentication: session cookie. State-changing requests (`POST`, `PUT`, `PATCH`, `DELETE`) require the `X-XSRF-TOKEN` header.

### 5.2 Conventions

**Standard status codes**

| Code | When |
|------|------|
| `200 OK` | Successful read/update |
| `201 Created` | Resource created (with `Location` header) |
| `204 No Content` | Successful delete / logout |
| `400 Bad Request` | Validation failure, malformed JSON, bad enum/date, business-rule violation |
| `401 Unauthorized` | Not logged in / bad credentials |
| `403 Forbidden` | Logged in but not permitted (role or ownership/assignment), or missing CSRF token |
| `404 Not Found` | Resource id does not exist |
| `409 Conflict` | Duplicate username/email, optimistic-lock conflict, unsafe delete/demote/disable |
| `429 Too Many Requests` | Login throttling |
| `500 Internal Server Error` | Unexpected error (generic message) |

**Error body** (all 4xx/5xx)

```json
{
  "timestamp": "2026-11-28T09:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/tasks",
  "fieldErrors": [
    { "field": "title", "message": "must not be blank" },
    { "field": "taskDate", "message": "must not be more than 30 days in the future" }
  ]
}
```

**Paged response**

```json
{ "content": [ /* items */ ], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3 }
```

**Common list query parameters:** `page`, `size`, `sort`, `from`, `to`, `q`, `tag`, plus resource-specific filters. For `MANAGER`/`ADMIN`, `recruitId` is **required** on diary list endpoints; for `NEW_RECRUIT` it is optional and must equal their own id (else `403`).

### 5.3 Auth & Profile

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| POST | `/api/auth/signup` | Anonymous | `SignupRequest` | `UserResponse` (session started) | 201, 400, 403 (signup disabled), 409 |
| POST | `/api/auth/login` | Anonymous | `{ "username": "ananya", "password": "…" }` (username or email) | `UserResponse` | 200, 400, 401, 429 |
| POST | `/api/auth/logout` | Any authenticated | — | — | 204 |
| GET | `/api/auth/me` | Any authenticated | — | `UserResponse` | 200, 401 |
| GET | `/api/auth/csrf` | Anyone | — | `{ "headerName": "X-XSRF-TOKEN", "token": "…" }` | 200 |
| GET | `/api/profile` | Any authenticated | — | `UserResponse` | 200, 401 |
| PUT | `/api/profile` | Any authenticated | `ProfileUpdateRequest` | `UserResponse` | 200, 400, 401, 409 |
| PUT | `/api/profile/password` | Any authenticated | `{ "currentPassword", "newPassword", "confirmPassword" }` | — | 204, 400, 401 |

```jsonc
// SignupRequest
{ "fullName": "Ananya Iyer", "username": "ananya", "email": "ananya@example.com",
  "password": "Welcome123", "confirmPassword": "Welcome123",
  "startDate": "2026-11-10", "jobTitle": "Software Engineer I", "department": "Engineering" }

// UserResponse
{ "id": 4, "username": "ananya", "email": "ananya@example.com", "fullName": "Ananya Iyer",
  "role": "NEW_RECRUIT", "jobTitle": "Software Engineer I", "department": "Engineering",
  "startDate": "2026-11-10", "enabled": true,
  "manager": { "id": 2, "fullName": "Rahul Mehta" },          // null if unassigned / not a recruit
  "createdAt": "2026-11-10T04:30:00Z", "lastLoginAt": "2026-11-28T03:55:00Z" }

// ProfileUpdateRequest
{ "fullName": "Ananya Iyer", "email": "ananya.iyer@example.com",
  "jobTitle": "Software Engineer I", "department": "Engineering" }
```

### 5.4 Tasks

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| GET | `/api/tasks` | RECRUIT (own); MANAGER (assigned, `recruitId` req.); ADMIN (`recruitId` req.) | Query: `recruitId, from, to, status, priority, tag, q, page, size, sort` | `Page<TaskResponse>` | 200, 400, 401, 403, 404 (recruit) |
| GET | `/api/tasks/{id}` | RECRUIT (own); MANAGER (assigned); ADMIN | — | `TaskResponse` | 200, 401, 403, 404 |
| POST | `/api/tasks` | RECRUIT | `TaskRequest` | `TaskResponse` | 201, 400, 401, 403 |
| PUT | `/api/tasks/{id}` | RECRUIT (own) | `TaskRequest` (+ `version`) | `TaskResponse` | 200, 400, 401, 403, 404, 409 |
| DELETE | `/api/tasks/{id}` | RECRUIT (own) | — | — | 204, 401, 403, 404 |

```jsonc
// TaskRequest
{ "title": "Set up local dev environment", "description": "Installed JDK 21, IntelliJ, cloned repos",
  "taskDate": "2026-11-11", "status": "COMPLETED", "priority": "HIGH",
  "timeSpentMinutes": 180, "tags": ["setup", "tooling"], "version": 0 }

// TaskResponse
{ "id": 12, "recruitId": 4, "title": "Set up local dev environment", "description": "…",
  "taskDate": "2026-11-11", "status": "COMPLETED", "priority": "HIGH", "timeSpentMinutes": 180,
  "completedAt": "2026-11-11T11:20:00Z", "tags": ["setup", "tooling"],
  "createdAt": "…", "updatedAt": "…", "version": 1 }
```

### 5.5 Issues

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| GET | `/api/issues` | RECRUIT (own); MANAGER (assigned, `recruitId` req.); ADMIN (`recruitId` req.) | Query: `recruitId, from, to, status, severity, category, tag, q, openFirst, page, size, sort` | `Page<IssueResponse>` | 200, 400, 401, 403, 404 |
| GET | `/api/issues/{id}` | RECRUIT (own); MANAGER (assigned); ADMIN | — | `IssueResponse` | 200, 401, 403, 404 |
| POST | `/api/issues` | RECRUIT | `IssueRequest` | `IssueResponse` | 201, 400, 401, 403 |
| PUT | `/api/issues/{id}` | RECRUIT (own) | `IssueRequest` (+ `version`) | `IssueResponse` | 200, 400, 401, 403, 404, 409 |
| DELETE | `/api/issues/{id}` | RECRUIT (own) | — | — | 204, 401, 403, 404 |

```jsonc
// IssueRequest
{ "title": "No access to staging Kubernetes cluster", "description": "kubectl returns Forbidden",
  "issueDate": "2026-11-12", "category": "ACCESS", "severity": "HIGH", "status": "RESOLVED",
  "resolution": "Platform team added me to the dev-staging group", "tags": ["k8s"], "version": 2 }

// IssueResponse = IssueRequest fields + { "id", "recruitId", "resolvedAt", "createdAt", "updatedAt", "version" }
```

### 5.6 Feedback Notes

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| GET | `/api/feedback` | RECRUIT (own diary, incl. manager-authored); MANAGER (assigned, `recruitId` req.); ADMIN (`recruitId` req.) | Query: `recruitId, from, to, source, sentiment, authorId, tag, q, page, size, sort` | `Page<FeedbackResponse>` | 200, 400, 401, 403, 404 |
| GET | `/api/feedback/{id}` | RECRUIT (own diary); MANAGER (assigned); ADMIN | — | `FeedbackResponse` | 200, 401, 403, 404 |
| POST | `/api/feedback` | RECRUIT (own diary); MANAGER (assigned recruit, `recruitId` required in body) | `FeedbackRequest` | `FeedbackResponse` | 201, 400, 401, 403, 404 (recruit) |
| PUT | `/api/feedback/{id}` | Author only (RECRUIT or currently-assigned MANAGER) | `FeedbackRequest` (+ `version`) | `FeedbackResponse` | 200, 400, 401, 403, 404, 409 |
| DELETE | `/api/feedback/{id}` | Author only | — | — | 204, 401, 403, 404 |

```jsonc
// FeedbackRequest
{ "recruitId": 4,                      // required for MANAGER; ignored for RECRUIT
  "feedbackDate": "2026-11-20", "source": "PEER", "givenBy": "Sam (code review)",
  "sentiment": "CONSTRUCTIVE", "content": "Split large PRs into smaller ones.",
  "tags": ["code-review"], "version": 0 }

// FeedbackResponse
{ "id": 7, "recruitId": 4, "author": { "id": 4, "fullName": "Ananya Iyer", "role": "NEW_RECRUIT" },
  "feedbackDate": "2026-11-20", "source": "PEER", "givenBy": "Sam (code review)",
  "sentiment": "CONSTRUCTIVE", "content": "…", "tags": ["code-review"],
  "editable": true,                    // computed for the caller
  "createdAt": "…", "updatedAt": "…", "version": 0 }
```

### 5.7 General Notes

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| GET | `/api/notes` | RECRUIT (own); MANAGER (assigned, `recruitId` req.); ADMIN (`recruitId` req.) | Query: `recruitId, from, to, pinned, tag, q, page, size, sort` | `Page<NoteResponse>` | 200, 400, 401, 403, 404 |
| GET | `/api/notes/{id}` | RECRUIT (own); MANAGER (assigned); ADMIN | — | `NoteResponse` | 200, 401, 403, 404 |
| POST | `/api/notes` | RECRUIT | `NoteRequest` | `NoteResponse` | 201, 400, 401, 403 |
| PUT | `/api/notes/{id}` | RECRUIT (own) | `NoteRequest` (+ `version`) | `NoteResponse` | 200, 400, 401, 403, 404, 409 |
| DELETE | `/api/notes/{id}` | RECRUIT (own) | — | — | 204, 401, 403, 404 |

```jsonc
// NoteRequest
{ "title": "Useful acronyms", "content": "SLO – Service Level Objective\nRFC – Request for Comments",
  "noteDate": "2026-11-13", "pinned": true, "tags": ["glossary"], "version": 0 }
```

### 5.8 Dashboard

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| GET | `/api/dashboard` | Any authenticated (shape depends on role) | — | `RecruitDashboard` \| `ManagerDashboard` \| `AdminDashboard` (field `type` discriminates) | 200, 401 |

```jsonc
// RecruitDashboard
{ "type": "RECRUIT", "onboardingDay": 18, "manager": { "id": 2, "fullName": "Rahul Mehta" },
  "tasksCompletedThisWeek": 5, "tasksInProgress": 2, "openIssues": 3, "openHighOrCriticalIssues": 1,
  "feedbackLast30Days": 4,
  "recentActivity": [ { "type": "TASK", "id": 12, "title": "…", "date": "2026-11-27", "badge": "COMPLETED" } ] }

// ManagerDashboard
{ "type": "MANAGER", "recruitCount": 2, "openIssues": 4, "openHighOrCriticalIssues": 1,
  "teamTasksCompletedThisWeek": 9,
  "needsAttention": [ { "recruitId": 5, "fullName": "Daniel Brooks", "reason": "1 CRITICAL issue open" } ],
  "recentActivity": [ { "recruitId": 4, "recruitName": "Ananya Iyer", "type": "ISSUE", "id": 3, "title": "…", "date": "…" } ] }

// AdminDashboard
{ "type": "ADMIN", "usersByRole": { "NEW_RECRUIT": 3, "MANAGER": 2, "ADMIN": 1 }, "disabledUsers": 0,
  "unassignedRecruits": 0, "entriesLast7Days": 21,
  "managerLoad": [ { "managerId": 2, "fullName": "Rahul Mehta", "recruitCount": 2 } ] }
```

### 5.9 Manager Team

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| GET | `/api/manager/recruits` | MANAGER | Query: `sort` | `TeamMemberSummary[]` | 200, 401, 403 |
| GET | `/api/manager/recruits/{recruitId}` | MANAGER (assigned) | — | `RecruitOverview` (profile + counts + recent activity) | 200, 401, 403, 404 |
| GET | `/api/recruits/{recruitId}/overview` | MANAGER (assigned), ADMIN | — | `RecruitOverview` | 200, 401, 403, 404 |

```jsonc
// TeamMemberSummary
{ "recruitId": 4, "fullName": "Ananya Iyer", "jobTitle": "Software Engineer I", "startDate": "2026-11-10",
  "onboardingDay": 18, "tasksCompletedLast7Days": 5, "openIssues": 2, "openHighOrCriticalIssues": 0,
  "lastActivityDate": "2026-11-27", "enabled": true }
```

### 5.10 Admin — User Management

| Method | Path | Roles | Request | Response | Status codes |
|--------|------|-------|---------|----------|--------------|
| GET | `/api/admin/users` | ADMIN | Query: `role, enabled, unassigned, q, page, size, sort` | `Page<UserResponse>` | 200, 400, 401, 403 |
| GET | `/api/admin/users/{id}` | ADMIN | — | `UserResponse` | 200, 401, 403, 404 |
| POST | `/api/admin/users` | ADMIN | `AdminUserCreateRequest` | `UserResponse` | 201, 400, 401, 403, 409 |
| PUT | `/api/admin/users/{id}` | ADMIN | `AdminUserUpdateRequest` (+ `version`) | `UserResponse` | 200, 400, 401, 403, 404, 409 |
| PUT | `/api/admin/users/{id}/manager` | ADMIN | `{ "managerId": 2 }` (or `null` to unassign) | `UserResponse` | 200, 400, 401, 403, 404 |
| PUT | `/api/admin/users/{id}/status` | ADMIN | `{ "enabled": false }` | `UserResponse` | 200, 400, 401, 403, 404, 409 |
| PUT | `/api/admin/users/{id}/password` | ADMIN | `{ "newPassword": "…" }` | — | 204, 400, 401, 403, 404 |
| DELETE | `/api/admin/users/{id}` | ADMIN | — | — | 204, 400 (self), 401, 403, 404, 409 |
| GET | `/api/admin/managers` | ADMIN | — | `[ { "id", "fullName", "recruitCount" } ]` (enabled managers, for pick-lists) | 200, 401, 403 |

```jsonc
// AdminUserCreateRequest
{ "fullName": "Meera Nair", "username": "meera", "email": "meera@example.com", "role": "NEW_RECRUIT",
  "password": "Welcome123", "managerId": 3, "startDate": "2026-11-17",
  "jobTitle": "QA Engineer", "department": "Quality" }

// AdminUserUpdateRequest — same fields minus password, plus "version"
```

### 5.11 Reports

| Method | Path | Roles | Request (query) | Response | Status codes |
|--------|------|-------|-----------------|----------|--------------|
| GET | `/api/reports/recruits/{recruitId}` | RECRUIT (self), MANAGER (assigned), ADMIN | `from` *(req)*, `to` *(req)*, `format=csv\|pdf` *(req)*, `sections` | File download | 200, 400, 401, 403, 404 |
| GET | `/api/reports/team` | MANAGER (own team), ADMIN (`managerId` req.) | `from`, `to`, `format`, `sections`, `managerId` (admin), `recruitIds` (optional subset) | File download | 200, 400, 401, 403, 404 |

**Response headers**

- CSV: `Content-Type: text/csv; charset=UTF-8` (with UTF-8 BOM for Excel), `Content-Disposition: attachment; filename="onboarding-diary_ananya_2026-11-01_2026-11-28.csv"`.
- PDF: `Content-Type: application/pdf`, `Content-Disposition: attachment; filename="…pdf"`.
- `Cache-Control: no-store`.

**CSV layout** (one file, one row per entry, sorted by recruit, date, type)

```
recruit_username,recruit_name,record_type,entry_date,title,status,priority_or_severity,category_or_source,sentiment,time_spent_minutes,tags,details,author,created_at
ananya,Ananya Iyer,TASK,2026-11-11,Set up local dev environment,COMPLETED,HIGH,,,180,setup;tooling,"Installed JDK 21…",Ananya Iyer,2026-11-11T05:00:00Z
ananya,Ananya Iyer,ISSUE,2026-11-12,No access to staging cluster,RESOLVED,HIGH,ACCESS,,,k8s,"kubectl returns Forbidden | Resolution: …",Ananya Iyer,…
```

**PDF layout** (A4 portrait)

1. Header: app name, report title ("Onboarding Diary — Ananya Iyer"), date range, generated-at timestamp, generated-by user.
2. Profile block: role, job title, department, start date, manager.
3. Summary table: tasks by status, total time spent, issues by status/severity, feedback by sentiment, notes count.
4. One section per selected category with a table of entries (date, title, key fields, details wrapped).
5. Footer: page *x* of *y*.

---

## 6. UI Flows & Screen Map

### 6.1 Design System

- The UI follows the project design system in `devin_context/design-system/` (currently on the `develop` branch): `tokens.css` is loaded after Bootstrap 5 and overrides its CSS variables (colors `#3457DC` primary, Open Sans, radii, shadows). No hard-coded colors or font sizes in page CSS.
- Button variants from the style guide map to actions: **Primary** — the main save/submit per view; **Primary rounded** — "+ New task" style quick-adds; **Tertiary** — cancel/filters/row actions; **Danger** — delete only.
- Each page is a static HTML file with a page-specific ES module (e.g. `tasks.html` + `js/tasks.js`) and shared modules `js/api.js` (fetch wrapper, CSRF header, error mapping), `js/auth.js` (current user, role-based nav), `js/ui.js` (toasts, modals, form errors).

### 6.2 Screen Map

```mermaid
flowchart TD
    L[Login] -->|success| ROLE{Role?}
    L --> S[Sign up] -->|success| RD
    ROLE -->|NEW_RECRUIT| RD[Recruit Dashboard]
    ROLE -->|MANAGER| MD[Manager Dashboard]
    ROLE -->|ADMIN| AD[Admin Dashboard]

    RD --> T[Task Log] & I[Issue Log] & F[Feedback] & N[Notes] & P[Profile]
    RD --> EX1[Export modal]
    T & I & F & N --> FORM[Create/Edit form modal]

    MD --> TV[Team View] --> RV[Recruit Diary View<br/>tabs: Overview/Tasks/Issues/Feedback/Notes]
    TV --> EX2[Team Export modal]
    RV --> EX3[Recruit Export modal]
    RV --> FB[Add feedback modal]

    AD --> UM[User Management] --> UF[Create/Edit user modal]
    UM --> AS[Assign manager modal]
    AD --> RV
```

**Global layout (all authenticated pages)**

```
┌───────────────────────────────────────────────────────────────────────┐
│ [≡] Onboarding Diary      Dashboard  Tasks  Issues  Feedback  Notes   │  ← links depend on role
│                                               Ananya Iyer ▾ (Profile, │
│                                                              Log out) │
├───────────────────────────────────────────────────────────────────────┤
│ Page title                                         [+ Primary action] │
│ ─────────────────────────────────────────────────────────────────────  │
│ content…                                                              │
└───────────────────────────────────────────────────────────────────────┘
```

- **Desktop (≥ 992 px):** top navbar with all links. **Tablet (768–991 px):** navbar collapses to hamburger. **Mobile (< 768 px):** hamburger, tables become stacked cards, modals become full-screen.
- Nav links per role — Recruit: Dashboard, Tasks, Issues, Feedback, Notes. Manager: Dashboard, Team. Admin: Dashboard, Users, Recruits.

### 6.3 Login & Signup

```
┌─────────────── Login ───────────────┐      ┌────────────── Sign up ──────────────┐
│  Onboarding Diary                   │      │  Full name        [_____________]   │
│  USERNAME OR EMAIL                  │      │  Username         [_____________]   │
│  [_____________________________]    │      │  Email            [_____________]   │
│  PASSWORD                           │      │  Password         [_____________]   │
│  [_____________________________]    │      │  Confirm password [_____________]   │
│  ⚠ Invalid username or password     │      │  Start date (opt) [yyyy-mm-dd ]     │
│  [        Log in (primary)       ]  │      │  Job title  (opt) [_____________]   │
│  New recruit? Create an account →   │      │  Department (opt) [_____________]   │
│                                     │      │  [   Create account (primary)   ]   │
│  Demo accounts (dev profile only)   │      │  Already have an account? Log in →  │
└─────────────────────────────────────┘      └─────────────────────────────────────┘
```

Flow: submit → `POST /api/auth/login` → on 200 redirect by role (`/recruit/dashboard.html`, `/manager/dashboard.html`, `/admin/dashboard.html`); on 401/429 show inline error; field errors from 400/409 are shown under each field. Visiting a protected page without a session redirects to `/login.html?next=…`.

### 6.4 Recruit Dashboard

```
┌───────────────────────────────────────────────────────────────────────┐
│ Welcome back, Ananya          Day 18 of onboarding · Manager: Rahul M. │
│                                                [Export report]          │
├────────────┬────────────┬──────────────────┬──────────────────────────┤
│ Tasks done │ In progress│ Open issues      │ Feedback (30 days)       │
│ this week 5│          2 │ 3  (1 HIGH)      │ 4                        │
├────────────┴────────────┴──────────────────┴──────────────────────────┤
│ Quick add:  (+ Task) (+ Issue) (+ Feedback) (+ Note)                  │
├───────────────────────────────────────────────────────────────────────┤
│ Recent activity                                                       │
│  ✔ TASK     Set up local dev environment         27 Nov  COMPLETED    │
│  ⚠ ISSUE    VPN drops every hour                 26 Nov  OPEN · HIGH  │
│  💬 FEEDBACK "Great first PR" — Rahul Mehta       25 Nov  POSITIVE     │
│  📝 NOTE     Useful acronyms                      24 Nov  📌            │
└───────────────────────────────────────────────────────────────────────┘
```

### 6.5 Task / Issue / Feedback / Notes Views (shared list pattern)

```
┌───────────────────────────────────────────────────────────────────────┐
│ Tasks                                                    (+ New task) │
├───────────────────────────────────────────────────────────────────────┤
│ FROM [date] TO [date]  STATUS [All ▾] PRIORITY [All ▾] TAG [____]     │
│ SEARCH [______________]                  [Apply] [Reset]              │
├──────────┬────────────────────────────┬───────────┬────────┬─────────┤
│ Date     │ Title                      │ Status    │ Prio   │ Actions │
├──────────┼────────────────────────────┼───────────┼────────┼─────────┤
│ 27 Nov   │ Set up local dev env       │ COMPLETED │ HIGH   │ ✎  🗑   │
│ 26 Nov   │ Read architecture docs     │ IN_PROG.  │ MEDIUM │ ✎  🗑   │
├──────────┴────────────────────────────┴───────────┴────────┴─────────┤
│ « 1 2 3 »                                   Showing 1–20 of 42        │
└───────────────────────────────────────────────────────────────────────┘
```

- **Create/Edit modal**: form fields per [§4.1](#41-field-validation); Primary "Save task", Tertiary "Cancel"; inline field errors from the API's `fieldErrors`; character counters on long text fields.
- **Delete**: confirmation dialog ("Delete this task? This cannot be undone." → Danger "Delete").
- **Issues view** adds: severity and category filters, coloured severity badges, "Open first" toggle, and a "Mark resolved" row action that opens a small modal requiring resolution text.
- **Feedback view** shows cards (not a table): date, sentiment badge, source/given-by, content, and a "From manager: \<name\>" ribbon for manager-authored notes (no edit/delete icons when `editable = false`).
- **Notes view** shows a card grid; pinned notes first with a 📌 toggle; content rendered as plain text with preserved line breaks.
- Filters are reflected in the URL query string so views are bookmarkable and the back button restores them.

### 6.6 Manager Team View & Recruit Diary View

```
┌───────────────────────────────────────────────────────────────────────┐
│ My team (2)                                       [Export team report]│
├──────────────┬────────────┬──────┬──────────┬───────┬────────┬────────┤
│ Recruit      │ Title      │ Day  │ Done (7d)│ Open  │ HIGH+  │ Last   │
├──────────────┼────────────┼──────┼──────────┼───────┼────────┼────────┤
│ Daniel Brooks│ Data Eng.  │ 11   │ 3        │ 2     │ 🔴 1   │ 27 Nov │ [View] [Export]
│ Ananya Iyer  │ SWE I      │ 18   │ 5        │ 2     │ 0      │ 27 Nov │ [View] [Export]
└──────────────┴────────────┴──────┴──────────┴───────┴────────┴────────┘
```

Recruit Diary View: header with profile, tabs **Overview | Tasks | Issues | Feedback | Notes**. Lists reuse the recruit components in read-only mode; the Feedback tab has "(+ Add feedback)".

### 6.7 Report Export Modal (recruit, manager and admin)

```
┌──────────────── Export report ────────────────┐
│ RECRUITS   (•) Whole team  ( ) Select…        │  ← team mode only
│            [☑ Ananya Iyer] [☑ Daniel Brooks]  │
│ RANGE      [Last 7 days][Last 30 days]        │
│            [Since start][This month]          │
│ FROM [2026-11-01]   TO [2026-11-28]           │
│ SECTIONS   ☑ Tasks ☑ Issues ☑ Feedback ☑ Notes│
│ FORMAT     (•) PDF   ( ) CSV                  │
│ ⚠ "From" must be on or before "To"            │
│                 [Cancel]  [Download (primary)]│
└───────────────────────────────────────────────┘
```

Flow: client-side validation → `GET /api/reports/...` via `fetch` → blob download with server-provided filename; on 400/403 show the error message in the modal; Download button shows a spinner and is disabled while generating.

### 6.8 Admin User Management

```
┌───────────────────────────────────────────────────────────────────────┐
│ Users                                                    (+ New user) │
│ ROLE [All ▾]  STATUS [All ▾]  ☐ Unassigned recruits only  SEARCH [___]│
├────────────────┬───────────┬──────────────┬─────────────┬──────┬──────┤
│ Name           │ Username  │ Role         │ Manager     │Status│      │
├────────────────┼───────────┼──────────────┼─────────────┼──────┼──────┤
│ Ananya Iyer    │ ananya    │ NEW_RECRUIT  │ Rahul Mehta │ ●    │ ⋮    │
│ Rahul Mehta    │ rahul     │ MANAGER      │ —           │ ●    │ ⋮    │
└────────────────┴───────────┴──────────────┴─────────────┴──────┴──────┘
 ⋮ menu: Edit · Assign manager · Reset password · Disable/Enable · Delete
```

- **Create/Edit user modal**: all user fields; "Manager" select appears only when Role = New Recruit; role change warnings (e.g. "This manager still has 2 recruits — reassign them first").
- **Assign manager modal**: select of enabled managers with their current recruit counts, plus "Unassigned".
- Conflicts (`409`) are shown as a dismissible alert with the server message.

---

## 7. Suggested Extensions (for Step 3)

Four candidate features; pick **two** to build after the core is complete and tested.

| # | Feature | User value | Effort | Risk |
|---|---------|-----------|--------|------|
| E1 | Global Cross-Category Search & Tag Filtering | High — find anything in one place | M | Low |
| E2 | Interactive Analytics Charts on Dashboard | High — visual progress for recruits and managers | M | Low |
| E3 | Guided 30-60-90 Day Onboarding Checklist | Very high — structures onboarding, measurable progress | L | Medium |
| E4 | Manager Review Comments & Status Sign-off | High — closes the feedback loop on entries | M | Low |

### E1. Global Cross-Category Search & Tag Filtering

- **Stories:** As any user, I can type in a global search box (navbar) and see matching tasks, issues, feedback and notes — within my permitted scope — grouped by type, with highlighted matches. I can click a tag chip anywhere to see all entries with that tag, and filter by multiple tags (AND/OR).
- **Data:** new `tags (id, name UNIQUE)` table plus join tables `task_tags`, `issue_tags`, `feedback_note_tags`, `general_note_tags`; Flyway migration moves the CSV `tags` column data into them. Optional H2 full-text index on title/description/content.
- **API:** `GET /api/search?q=&types=&tags=&match=all|any&recruitId=&from=&to=&page=` → `{ results: [{ type, id, recruitId, title, snippet, date, tags }], total }`; `GET /api/tags?recruitId=` → tag cloud with counts.
- **AC:** respects the same `AccessPolicy` scoping; results within 300 ms with seed data; empty `q` with tags still works.

### E2. Interactive Analytics Charts on Dashboard

- **Stories:** As a recruit, I see charts of my tasks completed per week, time spent per tag, and issues opened vs resolved over time. As a manager, I see the same per team with a recruit selector, plus a "time-to-resolve issues" trend. As an admin, I see entries per week across the organisation.
- **Tech:** Chart.js (CDN, MIT) on the client; server returns aggregated series.
- **API:** `GET /api/analytics/recruits/{id}?from&to&granularity=day|week` and `GET /api/analytics/team?from&to` → `{ series: [{ name, points: [{ x: "2026-W47", y: 5 }] }] }`.
- **AC:** charts are keyboard-accessible with a data-table fallback; clicking a bar opens the filtered list for that period.

### E3. Guided 30-60-90 Day Onboarding Checklist

- **Stories:** As an admin, I manage checklist templates (e.g. "Engineering onboarding") with items grouped by phase (Days 1–30, 31–60, 61–90) and a due-day offset. As a manager, I assign a template to a recruit (due dates computed from start date) and can add custom items. As a recruit, I tick items off (optionally linking a task as evidence) and see progress per phase. Overdue items are flagged on dashboards.
- **Data:** `checklist_templates`, `checklist_template_items (template_id, phase, title, description, due_day_offset, sort_order)`, `recruit_checklist_items (recruit_id, template_item_id NULL, title, phase, due_date, completed_at, linked_task_id NULL)`.
- **API:** `/api/admin/checklist-templates` CRUD; `POST /api/recruits/{id}/checklist` (assign template); `GET/PATCH /api/recruits/{id}/checklist/items/{itemId}`.
- **AC:** progress % per phase on recruit dashboard and team view; checklist section in PDF/CSV reports.

### E4. Manager Review Comments & Status Sign-off

- **Stories:** As a manager, I can comment on any task, issue or note of my recruits, and mark a task as "Reviewed/Approved" or an issue as "Acknowledged". I can sign off a recruit's week ("Week 47 reviewed — on track / needs support"). As a recruit, I see comments and review status on my entries and get an unread-comments badge.
- **Data:** `review_comments (id, entry_type, entry_id, recruit_id, author_id, body, created_at)`; columns `review_status`, `reviewed_by`, `reviewed_at` on `tasks` and `issues`; `weekly_signoffs (recruit_id, iso_week, manager_id, outcome, comment)`.
- **API:** `GET/POST /api/{tasks|issues|notes}/{id}/comments`; `PUT /api/tasks/{id}/review`; `POST /api/recruits/{id}/signoffs`.
- **AC:** only the assigned manager can comment/sign off; recruits can reply but not change review status; sign-offs appear in reports.

**Recommendation:** **E3 (Checklist)** + **E2 (Charts)** give the biggest visible impact for a demo; **E1 + E4** are the lowest risk. Final choice is yours.

---

## 8. Non-Functional Requirements

| Area | Requirement |
|------|-------------|
| Persistence | H2 file at `./data/onboarding-diary` (configurable via `app.datasource.path` / `SPRING_DATASOURCE_URL`); data survives restarts; `/data/` is git-ignored. |
| Startup | `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` starts the app on `http://localhost:8080` with seeded demo data on first run; the default profile does not seed. `./mvnw clean verify` runs all tests. |
| Performance | API p95 < 300 ms and report generation < 3 s for ≤ 1 000 entries on a laptop. |
| Accessibility | WCAG 2.1 AA basics: labelled inputs, visible focus, keyboard-operable modals, colour contrast per design tokens, status not shown by colour alone. |
| Responsiveness | Usable from 360 px to 1920 px wide; no horizontal scrolling on mobile. |
| Browser support | Latest two versions of Chrome, Edge, Firefox, Safari. |
| Logging | SLF4J/Logback; INFO for logins, user-management actions and report exports (who, what, when); never log passwords or entry content. |
| Testing | Unit tests for services/validation; `@DataJpaTest` for repositories; MockMvc security tests covering **every endpoint × every role** (allowed, 403, 401); report tests asserting CSV header/rows and that PDF bytes start with `%PDF`. |
| Configuration | `application.yml` + profiles `dev` (H2 console, demo-login hints) and `default`. |
| Documentation | README with run instructions, demo accounts, and a link to this document. |

---

## 9. Seed Demo Data

Inserted by `SeedDataLoader` (`ApplicationRunner`) **only when the `users` table is empty**, so restarts do not duplicate data. Entry dates are generated relative to the first-run date so the dashboards look current. Seeding is controlled by `app.seed.enabled`, which is `true` only in the `dev` profile, so a default install never contains the published demo credentials.

**Users** (demo password for all accounts: `Password123` — documented in README, dev/demo only)

| Username | Full name | Role | Manager | Job title | Start date (relative) |
|----------|-----------|------|---------|-----------|-----------------------|
| `admin` | Priya Sharma | `ADMIN` | — | HR Operations Lead | — |
| `rahul` | Rahul Mehta | `MANAGER` | — | Engineering Manager | — |
| `sarah` | Sarah Collins | `MANAGER` | — | QA Manager | — |
| `ananya` | Ananya Iyer | `NEW_RECRUIT` | Rahul Mehta | Software Engineer I | today − 18 days |
| `daniel` | Daniel Brooks | `NEW_RECRUIT` | Rahul Mehta | Data Engineer | today − 11 days |
| `meera` | Meera Nair | `NEW_RECRUIT` | Sarah Collins | QA Engineer | today − 25 days |

**Diary entries (per recruit, realistic content)**

- 8–12 **tasks** spread over their onboarding period across all statuses (e.g. "Set up laptop & SSO", "Complete security training", "Shadow on-call rotation", "First PR: fix typo in README", "Write integration test for payments API"), with tags and time spent.
- 3–5 **issues** in different categories/severities, mix of `OPEN`, `IN_PROGRESS`, `RESOLVED` (e.g. "No access to Jira project" — ACCESS/HIGH/RESOLVED; "Flaky test suite on CI" — TOOLING/MEDIUM/OPEN). Daniel has one open `CRITICAL` issue so the "Needs attention" list is populated.
- 3–4 **feedback notes**: self-reflection, peer feedback, and at least one note **authored by the assigned manager**.
- 2–3 **general notes**, one pinned (e.g. "Team acronyms", "People to meet in first month").

---

## 10. Assumptions & Open Questions

**Assumptions (please confirm or correct)**

1. Public self-signup is allowed and always creates an unassigned `NEW_RECRUIT` (switchable off via config).
2. Managers have **read-only** access to tasks, issues and general notes, and **write** access only to feedback notes they author.
3. Admins have **read-only** access to diary content (no editing of recruits' entries).
4. There is no "private" note type in core — everything in a recruit's diary is visible to their assigned manager and admins (the UI states this on the Notes page).
5. Each recruit has at most one manager at a time; no assignment history is kept in core.
6. `403` (not `404`) is returned when a resource exists but is outside the caller's scope, as requested.
7. Single time zone (`Asia/Kolkata` by default, configurable) for "today" and week boundaries (ISO weeks, Monday start).
8. Bootstrap 5 is themed with the existing design tokens from `devin_context/design-system/` rather than used with its default look.

**Open questions**

1. Should managers also be able to **update issue status** (e.g. mark an access issue resolved on the recruit's behalf)?
2. Do we need an **"onboarding complete"** state for recruits (e.g. auto-archive after 90 days)?
3. Should recruits be able to mark individual notes as **private** (hidden from manager)?
4. Is the demo password policy (8+ chars, letter + digit) sufficient, or should we require symbols/upper-case?

---

## 11. Glossary

| Term | Meaning |
|------|---------|
| Recruit | A user with role `NEW_RECRUIT`; owner of a diary. |
| Diary | All tasks, issues, feedback notes and general notes belonging to one recruit. |
| Entry | A single task, issue, feedback note or general note. |
| Entry date | The business date of an entry (`task_date`, `issue_date`, `feedback_date`, `note_date`) used for filtering and reports. |
| Assigned manager | The `MANAGER` referenced by a recruit's `manager_id`. |
| Onboarding day | `today − start_date + 1`. |
