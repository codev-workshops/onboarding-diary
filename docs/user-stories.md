# User stories

Stories for the Onboarding Diary MVP. Roles: **Admin**, **Manager**, **Recruit** (see
[requirements-gaps.md](./requirements-gaps.md) for the defaults referenced as `G<n>`). Endpoints are in
[api-spec.md](./api-spec.md); test IDs in [test-plan.md](./test-plan.md).

Priority: **P0** = MVP must-have, **P1** = MVP should-have.

## Auth

| ID | Story | Acceptance criteria | Priority |
| -- | ----- | ------------------- | -------- |
| US-AUTH-01 | As any user, I want to log in with email and password so that I can use the app. | Valid credentials → token + my profile, redirect to dashboard. Invalid or inactive account → generic "Invalid email or password" (`401`). | P0 |
| US-AUTH-02 | As any user, I want to log out so that nobody else can use my session. | Token discarded; protected pages redirect to `/login`. | P0 |
| US-AUTH-03 | As a new user, I must change my temporary password on first login so that only I know it. | When `mustChangePassword=true`, every page redirects to change-password until done (G3). | P0 |
| US-AUTH-04 | As any logged-in user, I want to change my password so that I can keep my account secure. | Requires current password; new password meets policy (G11). | P0 |
| US-AUTH-05 | As a user who forgot my password, I want to request a reset link so that I can regain access. | Always shows the same confirmation whether or not the email exists (G10). | P1 |
| US-AUTH-06 | As a user with a reset link, I want to set a new password so that I can log in again. | Token valid ≤ 30 min, single use; expired/used token → clear error. | P1 |
| US-AUTH-07 | As any user, I am sent back to login when my session expires so that I do not see stale data. | Any `401` clears the token and redirects to `/login?expired=1`. | P0 |

## Users

| ID | Story | Acceptance criteria | Priority |
| -- | ----- | ------------------- | -------- |
| US-USR-01 | As an admin, I want to create a user with a role and temporary password so that people can join. | Email unique (`409` otherwise); role one of `ADMIN`/`MANAGER`/`RECRUIT`. | P0 |
| US-USR-02 | As an admin, I want to list and search users by name, email, role and status so that I can manage them. | Paged, filterable list. | P0 |
| US-USR-03 | As an admin, I want to edit a user's name, email and role so that records stay correct. | Changing a manager's role away from `MANAGER` is rejected while they still have recruits. | P0 |
| US-USR-04 | As an admin, I want to assign or change a recruit's manager so that the right person follows them. | Only `RECRUIT` with an active `MANAGER` (G2). | P0 |
| US-USR-05 | As an admin, I want to deactivate/reactivate a user so that leavers lose access without losing history. | Deactivated user cannot log in; existing token rejected (G12). | P0 |
| US-USR-06 | As an admin, I want to trigger a password reset for a user so that I can help locked-out people. | Same token flow as US-AUTH-05. | P1 |
| US-USR-07 | As a manager, I want to see the list of my recruits so that I know who I am responsible for. | Only users where `manager_id = me`. | P0 |
| US-USR-08 | As any user, I want to view my own profile so that I can check my details and manager. | Shows name, email, role, manager, start date. | P1 |

## Tasks

| ID | Story | Acceptance criteria | Priority |
| -- | ----- | ------------------- | -------- |
| US-TASK-01 | As a recruit, I want to add an onboarding task with title, category, description and due date so that I can track my work. | Category from enum (G4); status starts `TODO`. | P0 |
| US-TASK-02 | As a manager, I want to create tasks for my recruits so that they know what to do. | Only for own recruits; `created_by` = manager (G15). | P0 |
| US-TASK-03 | As a recruit, I want to list my tasks filtered by status, category and due date so that I can focus. | Default sort: due date ascending; overdue highlighted (G18). | P0 |
| US-TASK-04 | As a recruit, I want to move a task through `TODO`/`IN_PROGRESS`/`BLOCKED`/`DONE` so that progress is visible. | Allowed transitions only (G5); `DONE` sets completion time. | P0 |
| US-TASK-05 | As a recruit, I want to edit or delete tasks I created so that my list stays accurate. | Cannot edit/delete manager-created tasks. | P0 |
| US-TASK-06 | As a manager, I want to see and update my recruits' tasks so that I can support them. | Scope = own recruits (G17). | P0 |
| US-TASK-07 | As an admin, I want to see and manage any task so that I can fix data problems. | Full access. | P1 |

## Issues

| ID | Story | Acceptance criteria | Priority |
| -- | ----- | ------------------- | -------- |
| US-ISS-01 | As a recruit, I want to raise an issue (title, description, priority, optional related task) so that blockers get attention. | Status starts `OPEN`; auto-assigned to my manager. | P0 |
| US-ISS-02 | As a recruit, I want to list my issues by status and priority so that I can follow them up. | Scoped list. | P0 |
| US-ISS-03 | As a manager, I want to see my recruits' issues and change their status so that blockers get resolved. | Transitions per G6; `RESOLVED` sets resolution time. | P0 |
| US-ISS-04 | As a recruit, I want to close or reopen my own issue so that its status reflects reality. | Only `RESOLVED`→`CLOSED`/`OPEN`. | P1 |
| US-ISS-05 | As a participant of an issue, I want to add comments so that we can discuss it. | Participants = reporter, their manager, admins (G7). | P0 |
| US-ISS-06 | As a comment author, I want to edit or delete my comment so that I can fix mistakes. | Author only; admin may delete any. | P1 |

## Feedback

| ID | Story | Acceptance criteria | Priority |
| -- | ----- | ------------------- | -------- |
| US-FB-01 | As a manager, I want to give written feedback (optional 1–5 rating) to a recruit so that they know how they are doing. | Only to own recruits; direction `MANAGER_TO_RECRUIT` (G8). | P0 |
| US-FB-02 | As a recruit, I want to give feedback to my manager about my onboarding so that the process improves. | Only to own manager; direction `RECRUIT_TO_MANAGER`. | P0 |
| US-FB-03 | As a recruit or manager, I want to see feedback I gave and received so that I can reflect on it. | Filter by direction; newest first. | P0 |
| US-FB-04 | As an admin, I want to view and delete inappropriate feedback so that the space stays professional. | Feedback otherwise immutable. | P1 |

## Notes

| ID | Story | Acceptance criteria | Priority |
| -- | ----- | ------------------- | -------- |
| US-NOTE-01 | As any user, I want to write a dated diary note so that I can record my onboarding journey. | Default private (G9). | P0 |
| US-NOTE-02 | As a note author, I want to mark a note private or shared so that I control who sees it. | Shared recruit notes visible to their manager only. | P0 |
| US-NOTE-03 | As a note author, I want to list, search, edit and delete my notes so that my diary stays useful. | Search by title/body text and date range. | P0 |
| US-NOTE-04 | As a manager, I want to read notes my recruits have shared so that I understand their experience. | Private notes never returned, also not to admins. | P1 |

## Dashboard and reports

| ID | Story | Acceptance criteria | Priority |
| -- | ----- | ------------------- | -------- |
| US-DASH-01 | As a recruit, I want a dashboard of my task counts by status, overdue tasks, open issues and latest feedback so that I see my progress at a glance. | Numbers match list endpoints. | P0 |
| US-DASH-02 | As a manager, I want a dashboard with each recruit's completion % and open issues so that I can spot who needs help. | Own recruits only. | P0 |
| US-DASH-03 | As an admin, I want org-wide counts (users by role, tasks by status, open issues) so that I can monitor the programme. | All data. | P1 |
| US-RPT-01 | As a manager/admin, I want a recruit progress report (tasks done/total, overdue, open issues per recruit) so that I can review onboarding. | Date range filter; JSON + CSV (G16). | P0 |
| US-RPT-02 | As a manager/admin, I want a task report by category and status so that I know where recruits struggle. | JSON + CSV. | P1 |
| US-RPT-03 | As a manager/admin, I want an issue aging report so that old blockers get attention. | Open issues grouped by age bucket (0–2, 3–7, >7 days). | P1 |
| US-RPT-04 | As a manager/admin, I want a feedback summary (count and average rating per recruit) so that I can see trends. | JSON + CSV. | P1 |
