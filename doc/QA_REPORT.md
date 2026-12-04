# V2 QA & Release Report (Epic 17)

Status: **Automated verification complete for V2 (Epics 10–17).** Release notes: [`RELEASE_NOTES_V2.md`](RELEASE_NOTES_V2.md). Operations: [`OPERATIONS.md`](OPERATIONS.md).

## V2.1 Automated Test Results

| Suite | Command | Result |
|---|---|---|
| Backend, H2 in-memory | `./mvnw verify` | 213/213 passing |
| Backend, PostgreSQL 16 | `./mvnw test` with `SPRING_DATASOURCE_*` overrides | 213/213 passing, plus the creator/assignee upgrade test |
| Backend, MariaDB 11 | `./mvnw test` with `SPRING_DATASOURCE_*` overrides | 213/213 passing, plus the creator/assignee upgrade test |
| Frontend | `npm test`, `npm run build` | 94/94 passing, clean type check and build |

Liquibase applies every V1 and V2 changeset on all three databases, and Hibernate `ddl-auto=validate` passes.

**Coverage:** backend 91.3% lines / 76.1% branches (JaCoCo); frontend 84.9% statements and lines / 77.9% branches (Vitest v8).

## V2.2 Cross-Feature Regression (V2QA-01)

`V2ReleaseRegressionIntegrationTest` runs one journey against GreenMail:

1. Sign-up lands in `EMAIL_VERIFICATION` (`no-store`) with entry pages blocked (`EMAIL_NOT_VERIFIED`); the emailed link verifies the account to `PENDING`.
2. The Admin Dashboard System row counts the pending account; the Admin activates it as `RECRUIT` in a department.
3. Recruit enrolls TOTP and receives recovery codes (`no-store`); enrollment rotates the session.
4. Forgot Password → emailed reset link → reset requires a TOTP code; old sessions are revoked.
5. Sign-in with the new password asks for the second factor before any JWT is issued.
6. Admin User Account Detail shows two-factor enrolled and email verified, is `no-store`, and contains no hashes or secrets.
7. Recruit creates an overdue task and links a new open issue: the task is `BLOCKED` on the Board (Recruit and Admin views) and the Dashboard shows Blocked 1 and Overdue 1; the Recruit gets no `system` object. Resolving the issue moves the task to `IN_PROGRESS`, and History records the link.
8. Captured logs contain none of the passwords, tokens, TOTP secret, recovery codes or SMTP credentials.

## V2.3 Requirements Traceability

| Stories | Backend tests | Frontend tests |
|---|---|---|
| Epic 10 platform (US-47, US-48) | `MailGatewayGreenMailTest`, `MailGatewayBulkheadTest`, `SmtpHealthMonitorTest`, `ExpiredDataPurgeJobTest`, `AdminNotificationIntegrationTest`, `BusinessTimeTest`, `MailPropertiesTest` | `NotificationsPage.test.tsx`, `AppLayout.test.tsx` |
| US-29 – US-39 Allowed domains and TOTP | `TwoFactorIntegrationTest`, `TwoFactorCryptoTest`, `RecoveryCodeServiceTest`, `SecurityPolicyPropertiesTest` | `TwoFactor.test.tsx`, `AuthPages.test.tsx` |
| US-40 – US-46, US-49 – US-52, US-65 Account recovery and User Account Detail | `AccountRecoveryIntegrationTest` | `AccountRecovery.test.tsx`, `ManageUsersPage.test.tsx` |
| US-54 – US-56 Departments and Task Categories | `ReferenceDataAdminIntegrationTest` | `ReferenceDataPages.test.tsx` |
| US-57 Creator / assignee | `TaskCreatorAssigneeIntegrationTest`, `TaskCreatorAssigneeMigrationTest` | `TaskPages.test.tsx` |
| US-58 – US-64 Work management | `TaskIssueLinkIntegrationTest`, `CommentIntegrationTest`, `HistoryIntegrationTest`, `TimeEntryIntegrationTest`, `TaskBoardIntegrationTest` | `CommentsPanel.test.tsx`, `HistoryPanel.test.tsx`, `TimeEntriesPanel.test.tsx`, `TaskBoard.test.tsx` |
| US-53 and Dashboard V2 | `DashboardIntegrationTest`, `AccountRecoveryIntegrationTest` (SMTP warning) | `DashboardPage.test.tsx`, `BreakdownPieChart.test.tsx` |
| V2QA-01 cross-feature | `V2ReleaseRegressionIntegrationTest` | n/a |

---

# V1 QA & Release Readiness Report (Epic 9)

Status: **Automated and live UI end-to-end verification complete.**

## 1. Automated Test Results

| Suite | Command | Result |
|---|---|---|
| Backend, H2 in-memory | `./mvnw verify` | 45/45 passing |
| Backend, PostgreSQL 16 | `./mvnw test` with `SPRING_DATASOURCE_*` overrides | 45/45 passing |
| Backend, MariaDB 11 | `./mvnw test` with `SPRING_DATASOURCE_*` overrides | 45/45 passing |
| Frontend | `npm test`, `npm run build` | 29/29 passing, clean type check and build |

On PostgreSQL 16 and MariaDB 11, the packaged jar also starts with the `postgres` and `mariadb` profiles. All 10 Liquibase changesets apply and Hibernate `ddl-auto=validate` passes.

## 2. Coverage

**Backend (JaCoCo):** 85.5% lines, 68.6% branches overall.

| Package | Lines | Branches |
|---|---:|---:|
| `controller` | 99% | 100% |
| `mapper` | 100% | 100% |
| `dto` | 98% | 93% |
| `config` | 93% | 50% |
| `export` | 93% | 80% |
| `security` | 89% | 73% |
| `service` | 84% | 67% |
| `exception` | 77% | 60% |
| `domain` | 72% | 58% |

**Frontend (Vitest v8):** 78.1% statements and lines, 66.8% branches. Run `npm run test:coverage` for the per-file report.

## 3. Requirements Traceability

| Stories | Backend tests | Frontend tests |
|---|---|---|
| US-01 – US-05 Auth, Pending gate, Profile, Password | `AuthAndAccountIntegrationTest`, `JwtServiceTest`, `OnboardingDiaryApplicationTests` | `AuthPages.test.tsx`, `AppLayout.test.tsx` |
| US-06 – US-08 Manage Users, assignment, disable + handover | `AdminAndRecruitIntegrationTest` | `ManageUsersPage.test.tsx` |
| US-09 – US-12 Tasks | `TaskIntegrationTest`, `StateMachineTest` | `TaskPages.test.tsx` |
| US-13 – US-16 Issues | `IssueIntegrationTest`, `StateMachineTest` | `IssuePages.test.tsx` |
| US-17 – US-19 Feedback | `FeedbackIntegrationTest`, `StateMachineTest` | `FeedbackPages.test.tsx` |
| US-20 – US-22 Additional Notes | `AdditionalNoteIntegrationTest`, `StateMachineTest` | `NotePages.test.tsx` |
| US-23 – US-25 Dashboards | `DashboardIntegrationTest` | `DashboardPage.test.tsx` |
| US-26 – US-28 Reports and CSV | `ReportIntegrationTest`, `CsvWriterUtilTest` | `ReportsPage.test.tsx` |
| Cross-cutting: pagination, errors, schema | `PaginationUtilsTest`, `GlobalExceptionHandlerTest`, `LiquibaseSchemaAndSeedTest` | n/a |

## 4. Live UI End-to-End Journey

The following journey across all four roles was run in Chrome on a fresh database and passed (follow-ups fixed in PR #154):

1. Sign up and land on the Pending gate.
2. Admin activates the account.
3. Recruit performs CRUD and state transitions on Tasks, Issues, Feedback, and Notes.
4. Detail pages, pagination, and multi-select filter pills work.
5. Inline and `/reports` CSV downloads work.
6. Manager handover on disable works.
7. Session revocation takes effect.
