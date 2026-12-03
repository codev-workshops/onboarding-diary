# V1 QA & Release Readiness Report (Epic 9)

Status: **Automated verification complete. Live UI end-to-end verification is pending.**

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

## 4. Pending: Live UI End-to-End Journey

The following journey across all four roles still needs to be run in a browser:

1. Sign up and land on the Pending gate.
2. Admin activates the account.
3. Recruit performs CRUD and state transitions on Tasks, Issues, Feedback, and Notes.
4. Detail pages, pagination, and multi-select filter pills work.
5. Inline and `/reports` CSV downloads work.
6. Manager handover on disable works.
7. Session revocation takes effect.
