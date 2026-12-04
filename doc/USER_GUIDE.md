# Onboarding Diary — User Guide

This guide walks through Onboarding Diary by role — **Getting Started**, **Recruit**, **Manager**, and **Admin** — covering all V1, V2, and V3 workflows.

---

## 1. Getting Started

### Sign Up & Account Activation
1. Open the application URL (locally `http://localhost:5173`) and click **Sign Up**.
2. Enter your name, work email, and password. If your organisation restricts email domains, use an approved domain.
3. If email verification is enabled, open the verification link sent to your inbox within 24 hours.
4. New accounts start in **Pending** status until an Admin assigns your role, department, and (for Recruits) your manager.

### Sign In, Two-Factor Authentication & Account Settings
- Sign in with your email and password. If two-factor authentication (TOTP) is **Optional** or **Mandatory** for your role, scan the QR code with an authenticator app and enter the 6-digit code.
- Use **Forgot Password** on the sign-in screen to request a password reset email when SMTP is configured.
- Open **Account** from the top-right menu to change your password, enrol or disable TOTP (when optional), or sign out of all active sessions.

### Global Search
Every signed-in user can search across **Tasks**, **Issues**, **Feedback**, and **Notes** from the search bar in the top app bar (or by visiting `/search`). Results are strictly scoped to what your role is permitted to see, and can be filtered by record type, tags (Any/All), recruit, and department.

![Global Search](screenshots/global-search.png)

---

## 2. Recruit Guide

### Dashboard & Analytics
Your **Dashboard** gives a live view of your onboarding progress:
- **KPI cards & pie charts:** total tasks, completion %, drafts, blocked tasks, overdue tasks, **Tasks by Priority**, **Blocked Tasks by Priority**, and **Open Issues by Severity** pie charts, and recent entries.
- **Checklist Progress cards:** each onboarding checklist run assigned to you shows completed vs. assigned tasks, estimated hours, logged hours, and overdue count. Clicking a checklist card opens the Task Log pre-filtered to that checklist.
- **Tag Cloud, Tasks by Category & Overdue by Days:** click any tag or category bar to jump directly to matching records.
- **Time-Series Trends:** directly below the dedicated **Date Range** filter (defaulting to rolling **Last 12 Months**, with **All Time** and custom From/To options), view **Task Trend** (created vs. completed tasks) and **Issue Trend** (published vs. resolved issues) dual-series line charts at Day, Week, or Month granularity. Every chart includes a **View as table** toggle and hides the chart with an empty-state message when no data exists in range.

![Recruit Dashboard](screenshots/recruit-dashboard.png)

### Managing Tasks (List & Kanban Board)
- Open **Tasks** to view both self-created tasks and Manager-assigned or Checklist-generated tasks.
- Filter by status, priority, category, checklist, overdue, or multiple **Tags** (matching **Any** or **All**).
- On a task detail page you can edit allowed fields, move status along valid transitions (`DRAFT` → `TODO` → `IN_PROGRESS` → `COMPLETED`, or `BLOCKED` when linked to an open issue), link/unlink issues, add **Comments**, log time on the **Time** tab, and review the **History** tab.
- Switch to **Board** view for a Kanban layout (`Drafts`, `To Do`, `In Progress`, `Blocked`, `Completed`). Dragging cards moves them along valid transitions; dropping onto **Blocked** prompts you to link an open issue.

![Recruit Task Log](screenshots/recruit-task-log.png)

![Recruit Task Board](screenshots/recruit-task-board.png)

### Issues, Feedback, Notes & Personal Progress Summary
- **Issues:** create drafts, publish to `OPEN`, tag issues, link them to blocked tasks, and collaborate via comments until resolved.
- **Feedback:** draft and submit `POSITIVE`, `SUGGESTION`, or `CONCERN` entries for your manager.
- **Additional Notes:** keep `PRIVATE` notes (visible only to you) or publish `SHARED` notes with tags.
- **Progress Summary (`/reports`):** view your own **Recruit Progress Summary** and print/save it as an A4 PDF using the **Print / Save PDF** button.

---

## 3. Manager Guide

### Monitoring Your Team
- **Dashboard:** use the **Recruit** filter at the top to switch between all your direct reports and a single recruit. Review KPIs, blocked/overdue counts, checklist progress, category breakdown, tag cloud, and time-series trends.
- **Assigning & Reviewing Work:** create tasks directly for active recruits assigned to you, tag tasks, leave comments on published tasks/issues/feedback/notes, and **Acknowledge & close** resolved items.

### Department Onboarding Checklists
- Open **Checklists** to create and maintain reusable templates for your department.
- Each checklist has a **Mode**:
  - **AUTO** (when enabled): automatically generates tasks when a recruit is activated into your department with a manager, or transfers into your department.
  - **MANUAL** (when enabled): open the checklist, select a recruit in your department who has not yet received it, and click **Generate**. Each checklist runs at most once per recruit.
- Template rows define title, description, category, priority, optional estimate, and optional **Due in N days** (computed from generation date in the business time zone). Editing a template affects future runs only.

![Onboarding Checklists](screenshots/checklists-page.png)

### Management Reports, CSV Exports & Print-to-PDF
Open **Reports** to access four V3 management reports (plus V1/V2 log CSV exports):
1. **Team / Manager Rollup:** one row per recruit currently assigned to you with tasks completed, blocked, overdue, open high/critical issues, checklist completion %, and last activity date. Click a recruit name to open their Progress Summary.
2. **Open Blockers & High-Severity Issues:** all open `HIGH`/`CRITICAL` issues and `BLOCKED` tasks across your team.
3. **Feedback Themes Summary:** counts of submitted/acknowledged feedback by type (`POSITIVE`, `SUGGESTION`, `CONCERN`) within the selected date range.
4. **Recruit Progress Summary (`/reports/progress/:recruitId`):** comprehensive single-recruit dossier covering KPIs, checklist runs, tasks by category (bar) and priority (pie), issues by severity / status / resolution-time buckets (three pies with average days to resolve), and feedback by type (pie). Click **Export PDF** to print a clean A4 layout with repeating page headers and no navigation chrome.

All four management reports support **Export CSV** using the active filters.

![Manager Team Rollup](screenshots/manager-team-rollup.png)

![Recruit Progress Summary](screenshots/recruit-progress-summary.png)

---

## 4. Admin Guide

### Admin Dashboard & System Health
The Admin **Dashboard** displays a **System** row above the filters (unaffected by recruit/department filters) highlighting:
- **Mail server warning** (when SMTP is not configured or unhealthy)
- **Pending Accounts** awaiting role activation
- **Awaiting Email Verification**
- **Unacknowledged Notifications**

Below the filter bar, Admins can filter analytics across any **Department** or **Recruit**.

![Admin Dashboard](screenshots/admin-dashboard.png)

### Managing Users & Account Recovery
- Open **Manage Users** (`/admin/users`) to filter accounts by role, status, email verification state, or search query.
- Click any user to open **User Account Detail** (`/admin/users/:id`) to:
  - Assign role (`RECRUIT`, `MANAGER`, `ADMIN`), department, and manager. Activating a recruit with both a department and manager sets their system `recruit_since` date and triggers enabled **AUTO** checklists for that department.
  - Disable or re-enable accounts, issue temporary passwords, resend verification emails, delete unverified accounts, or reset TOTP two-factor authentication.

![Admin Manage Users](screenshots/admin-manage-users.png)

### Reference Data, Checklists & Organisation Reports
- **Departments & Task Categories:** manage departments and global or department-scoped task categories.
- **Checklists:** Admins can create, edit, enable/disable, and run checklists across **all** departments.
- **Reports:** Admins can run **Team / Manager Rollup**, **Open Blockers & High-Severity Issues**, **Feedback Themes Summary**, and **Recruit Progress Summary** across the entire organisation, optionally filtered by department or manager.
