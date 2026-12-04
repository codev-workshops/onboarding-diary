# Onboarding Diary Application — Software Architecture Document

**Status:** Approved (Finalized for UX & Development)  
**Requirements Baseline:** [`doc/REQUIREMENTS.md`](./REQUIREMENTS.md)  
**Original Brief:** [`doc/reference/Onboarding_Diary_App_Requirements.pdf`](./reference/Onboarding_Diary_App_Requirements.pdf)  
**V2 Refinement:** Section 15 holds the V2 architecture for allowed signup domains and TOTP 2FA (Draft — under refinement).

---

## 1. Architectural Goals & Design Principles

This architecture translates the approved V1 requirements in `doc/REQUIREMENTS.md` into a clean, maintainable, and database-portable full-stack system while keeping clear extension seams for V2 (Step 3 extensions) and V3 (future organizational workflows).

Core principles:
1. **Zero SQL in Application & Migration Code (Database Portability):** The system uses **Spring Data JPA** (derived queries, JPA `Specification`, and standard JPQL — zero `nativeQuery = true`) paired with **Liquibase YAML changelogs** so switching from H2 to **PostgreSQL** or **MariaDB** requires only a Spring Profile and JDBC driver change — zero code or migration rewrites.
2. **Low-Resource Exercise Footprint:** File-based **H2** is used for local development (and in-memory H2 for automated tests) **strictly to reduce resource consumption for this exercise** — not as a production database recommendation.
3. **Privacy-by-Default & Server-Side Invariants:** Every privacy rule (`DRAFT` / `PRIVATE` isolation), role gate (`PENDING` lockout, `DISABLED` rejection), state-machine transition, and Manager handover invariant is enforced on the server inside explicit service/transaction boundaries — never trusted to the frontend.
4. **Clean Separation of Concerns:** Dedicated Request/Response DTOs (never exposing JPA entities over HTTP), layered backend packages, feature-oriented React modules, and OpenAPI-documented REST contracts.
5. **One State-Changing API Call = One ACID Transaction (No Client Orchestration):** Every REST endpoint that mutates database state maps to a single `@Transactional` service boundary. The API is shaped around atomic user actions so the frontend never orchestrates multi-step write sequences that could leave partial state behind.
6. **Pragmatic V1 with Clean V2/V3 Seams:** Only V1 features are built in Phase 1, while schema and module boundaries intentionally accommodate V2 extensions (e.g., Task ↔ Issue linking, TOTP 2FA, allowed signup domains, Dashboard Tag Cloud) and V3 organizational transfers without breaking changes.

---

## 2. Architecture Decision Records (ADRs)

| ADR | Decision | Rationale & Tradeoffs |
|---|---|---|
| **ADR-01** | **Monorepo layout (`backend/`, `frontend/`, `doc/`)** | Keeps API contract, UI, migrations, and documentation versioned together in one PR workflow. |
| **ADR-02** | **File-based H2 (`dev`) & in-memory H2 (`test`) for this exercise** | **Chosen strictly to reduce resource consumption on this exercise** (no Docker/database daemon required to run or evaluate locally). Production targets PostgreSQL or MariaDB via Spring Profiles. **No data migration between database engines is supported** — the target database must be decided before deployment. |
| **ADR-03** | **Liquibase (YAML) instead of Flyway (SQL)** | Eliminates dialect-specific DDL SQL completely. Every table, constraint, index, and seed dataset is expressed in DB-agnostic YAML changelogs that run identically on H2, PostgreSQL, and MariaDB. |
| **ADR-04** | **UUID primary keys across all entities** | Avoids auto-increment dialect quirks, prevents ID enumeration in REST URLs, and simplifies future data merges. Because UUIDs are non-sequential, the least-reports Manager auto-assignment tie-breaker selects whichever tied Manager the query returns first. |
| **ADR-05** | **JWT + DB-backed `account_status` & `tokens_valid_after` validation** | Every authenticated request validates the JWT signature/expiry **and** loads the user's `account_status`, `role`, and `tokens_valid_after` from the DB. This gives immediate session revocation on Admin disablement, password change, logout, or user-triggered "Sign out all sessions" — with zero Redis/session-store overhead. |
| **ADR-06** | **Strict Entity ↔ DTO separation & service-layer state machines** | Prevents over-posting (`role`, `owner_id`, `manager_id` cannot be tampered with) and guarantees consistent `409 Conflict` / `400 Bad Request` enforcement regardless of client. |
| **ADR-07** | **CSV-only exports via Apache Commons CSV (no PDF for tabular reports)** | The original brief requests *"Download as PDF or CSV"*. CSV fits tabular onboarding logs natively and includes CSV formula-injection neutralization. **Policy:** No PDF reports will be built until a specific future report genuinely requires formatting/layout that CSV cannot support (tabular PDFs add layout overhead without adding value over CSV). *V3: amended by ADR-36 — the Recruit Progress Summary PDF uses browser print (Section 23).* |
| **ADR-08** | **Single-call transactional REST API (no client-side orchestration)** | Every state-changing REST endpoint executes inside one `@Transactional` service method; every atomic user action (e.g., manager disable + handover, role activation + auto-assignment/auto-claim, issue update + resolve) is exposed as a single endpoint so partial failures roll back completely. |
| **ADR-09** | **Optimistic locking via JPA `@Version` + client-sent `version` on `PATCH`** | All mutable domain entities (`users`, `tasks`, `issues`, `feedback`, `additional_notes`) inherit a `BIGINT version` column (`@Version`). Response DTOs include `version`, and `PATCH` requests must send the loaded `version` — preventing both concurrent DB lost updates and stale browser-tab overwrites (`409 OPTIMISTIC_LOCK_CONFLICT`). |
| **ADR-10** | **In-process Spring Boot caching only (no Redis / external cache)** | Uses Spring Boot's built-in `@EnableCaching` strictly where it improves performance without risking stale data (e.g., read-only reference data `departments` and `task_categories`, with `@CacheEvict` ready for V2 Admin CRUD). Security/revocation state (`account_status`, `tokens_valid_after`, `role`) and mutable diary records are never cached without guaranteed eviction. |

---

## 3. High-Level System Architecture

```mermaid
flowchart LR
    Browser["Browser (React + TypeScript + MUI)"]

    subgraph Frontend["Frontend (Vite Dev Server / Static SPA)"]
        Router["React Router v6 + Role Guards"]
        Query["TanStack Query + Axios"]
        Forms["React Hook Form + Zod"]
    end

    subgraph Backend["Backend (Spring Boot 3.4 / Java 17+)"]
        Sec["Spring Security + JWT Filter\n(DB check: account_status & tokens_valid_after)"]
        API["REST Controllers + OpenAPI 3.1\n(@RestControllerAdvice Error Envelope)"]
        Exp["Export Engine (Presentation Layer)\n(Apache Commons CSV — DTOs → CSV; PDF in V3)"]
        Svc["Domain Services\n(State Machines, Scoping, Handover Tx)"]
        JPA["Spring Data JPA\n(Repositories + Specifications, Zero Native SQL)"]
        LB["Liquibase YAML Runner"]
    end

    DB[("Relational DB\nDev: File H2 | Test: Mem H2\nProd-ready: PostgreSQL / MariaDB")]

    Browser --> Frontend
    Query -->|"HTTPS / REST JSON + Bearer JWT"| Sec
    Sec --> API
    API --> Svc
    API -->|"Scoped DTOs"| Exp
    Svc --> JPA
    JPA --> DB
    LB -->|"Startup Schema & Seed"| DB
```

### Local Development vs. Production Topology
- **Local Development (`dev` profile):** Vite dev server (`http://localhost:5173`) proxies `/api/**` to Spring Boot (`http://localhost:8080`). Spring Boot persists to a local file-based H2 database (`./data/onboarding-diary`) managed by Liquibase.
- **Automated Tests (`test` profile):** Spring Boot uses an isolated in-memory H2 database (`jdbc:h2:mem:testdb`) initialized by the exact same Liquibase changelogs.
- **Production (`postgres` / `mariadb` profile):** Built frontend static assets served behind a reverse proxy (or CDN/Nginx) routing `/api/**` to Spring Boot connected to PostgreSQL or MariaDB with secrets supplied via environment variables.

---

## 4. Technology Stack & Target Runtimes

| Layer | Technology | Version / Notes |
|---|---|---|
| **Backend Runtime** | Java LTS + Maven Wrapper (`./mvnw`) | **Java 17 LTS** (matches VM runtime; Java 21 LTS compatible) |
| **Backend Framework** | Spring Boot | **3.4.x** (`spring-boot-starter-web`, `data-jpa`, `security`, `validation`, `actuator`) |
| **API Documentation** | `springdoc-openapi-starter-webmvc-ui` | OpenAPI 3.1 JSON (`/v3/api-docs`) + Swagger UI (`/swagger-ui.html`) |
| **Boilerplate Reduction** | Lombok | `@Getter`, `@Setter`, `@Builder`, `@RequiredArgsConstructor` (avoid `@Data` on JPA entities) |
| **Migrations** | Liquibase Core (`liquibase-core`) | YAML changelogs only — zero raw SQL |
| **Auth & Crypto** | `jjwt` (JJWT 0.12.x) + Spring `BCryptPasswordEncoder` | HMAC-SHA256 (`HS256`) signed JWTs + BCrypt password hashing (cost 10+) |
| **CSV Export** | Apache Commons CSV | Streaming UTF-8 CSV exports with formula-injection neutralization (PDF deferred to V3) |
| **Database (Exercise)** | H2 Database | File-based (`dev`) / in-memory (`test`) — **chosen strictly to reduce exercise resource consumption** |
| **Database (Prod-Ready)** | PostgreSQL / MariaDB | Supported via Spring Profiles + JDBC driver dependency (zero code/changelog changes) |
| **Frontend Runtime** | Node.js LTS | **Node 20+ LTS** (v24 available on VM) |
| **Frontend Framework** | React + TypeScript + Vite | React 18/19, strict TypeScript (`"strict": true`) |
| **UI Library** | Material UI (MUI v6) + `@mui/x-date-pickers` + `dayjs` | Responsive layout, accessible tables, dialogs, date pickers |
| **Routing & Data** | React Router v6 + TanStack Query v5 + Axios | Role/status route guards, server-state caching, centralized JWT/401 handling |
| **Forms & Validation** | React Hook Form + Zod (`@hookform/resolvers`) | Schema-driven validation matching backend rules |
| **Backend Testing** | JUnit 5, Mockito, AssertJ, Spring Test (`MockMvc`), JaCoCo | Unit tests + `@WebMvcTest` + `@DataJpaTest` + `@SpringBootTest` |
| **Frontend Testing** | Vitest, React Testing Library, `@testing-library/user-event`, MSW | Component, form, guard, and mocked-API integration tests |

---

## 5. Monorepo Structure & Backend Package Layout

### 5.1 Repository Layout
```text
onboarding-diary/
├── doc/
│   ├── reference/
│   │   └── Onboarding_Diary_App_Requirements.pdf
│   ├── REQUIREMENTS.md
│   └── ARCHITECTURE.md
├── backend/
│   ├── mvnw / mvnw.cmd
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/onboardingdiary/
│       │   │   ├── OnboardingDiaryApplication.java
│       │   │   ├── config/          # SecurityConfig, OpenApiConfig, CorsConfig, BootstrapAdminRunner
│       │   │   ├── security/        # JwtService, JwtAuthenticationFilter, AuthenticatedUser, AccessScopeResolver
│       │   │   ├── exception/       # ApiException, ApiError, GlobalExceptionHandler (@RestControllerAdvice)
│       │   │   ├── controller/      # AuthController, AccountController, AdminUserController, ReferenceController,
│       │   │   │                    # TaskController, IssueController, FeedbackController, NoteController,
│       │   │   │                    # DashboardController, ReportController
│       │   │   ├── export/          # CsvReportWriter (presentation-layer DTO -> CSV renderer)
│       │   │   ├── dto/             # Request/Response DTOs grouped by subpackage (auth, admin, task, issue, feedback, note, dashboard)
│       │   │   ├── mapper/          # Entity <-> DTO mappers
│       │   │   ├── service/         # AuthService, AccountService, AdminUserService, ReferenceService,
│       │   │   │                    # TaskService, IssueService, FeedbackService, NoteService, DashboardService
│       │   │   ├── repository/      # Spring Data JPA repositories & Specifications (zero native SQL)
│       │   │   └── domain/          # @MappedSuperclass (BaseEntity, OwnedDiaryEntry), JPA entities (User, Department,
│       │   │                        # TaskCategory, Task, Issue, Feedback, AdditionalNote, NoteTag) & state-machine enums
│       │   └── resources/
│       │       ├── application.yml
│       │       ├── application-dev.yml
│       │       ├── application-postgres.yml
│       │       ├── application-mariadb.yml
│       │       └── db/changelog/
│       │           ├── db.changelog-master.yaml
│       │           ├── 001-initial-schema.yaml
│       │           └── 002-seed-reference-and-admin.yaml
│       └── test/
│           ├── java/com/onboardingdiary/...
│           └── resources/application-test.yml
└── frontend/
    ├── package.json
    ├── vite.config.ts
    ├── tsconfig.json
    └── src/
        ├── main.tsx
        ├── App.tsx
        ├── theme/                   # MUI theme & responsive typography
        ├── api/                     # Axios client, auth interceptor, endpoint modules, TS types
        ├── auth/                    # AuthContext, token storage, RouteGuards
        ├── components/              # Layout shell, ConfirmDialog, StatusChip, ExportButtons
        ├── features/
        │   ├── auth/                # LoginPage, SignupPage
        │   ├── account/             # AccountPage (profile, password change, revoke sessions)
        │   ├── dashboard/           # DashboardPage (stat cards, priority/severity breakdowns, recent feed)
        │   ├── tasks/               # TasksPage, TaskFormDialog, TaskDetailDialog
        │   ├── issues/              # IssuesPage, IssueFormDialog, IssueDetailDialog
        │   ├── feedback/            # FeedbackPage, FeedbackFormDialog
        │   ├── notes/               # NotesPage, NoteFormDialog, TagChipsInput
        │   ├── reports/             # ReportsPage
        │   └── admin/               # AdminUsersPage, EditUserDialog, DisableManagerHandoverDialog
        └── test/                    # Vitest setup, MSW handlers, test utilities
```

### 5.2 Backend Layering Rules
- **Controllers** handle HTTP binding, `@Valid` DTO validation, OpenAPI annotations, and HTTP status mapping only. No business logic or repository access.
- **Export Engine (Presentation Layer)** sits alongside Controllers as a stateless renderer (`DTOs → CSV`; pluggable for PDF in V3). `ReportController` fetches the exact same scoped Response DTOs from the Domain Services (`TaskService`, `IssueService`, `FeedbackService`, `NoteService`) that power the JSON API and passes them to the Export Engine — **zero repository or JPA entity dependency** in export code, guaranteeing 100% parity with what users see in the UI.
- **Services** own `@Transactional` boundaries, authorization/ownership checks, state-machine validation, manager stamping, and handover workflows.
- **Repositories** extend `JpaRepository<Entity, UUID>` and `JpaSpecificationExecutor<Entity>`. Only derived queries, JPA `Specification`, and portable JPQL are permitted — **never** `nativeQuery = true`.
- **Entities** are persistence models only; they are never serialized directly in controller responses or accepted directly as request bodies. Common fields are abstracted via JPA `@MappedSuperclass` + Spring Data JPA Auditing (`@EnableJpaAuditing`):
  - `BaseEntity` (`@MappedSuperclass`): `id` (UUID), `version` (`@Version`), `createdAt` (`@CreatedDate`, non-updatable), `updatedAt` (`@LastModifiedDate`) — inherited by `User` and all diary entities.
  - `OwnedDiaryEntry extends BaseEntity` (`@MappedSuperclass`): `owner` (`owner_id`, immutable), `entryDate` (`entry_date`), `department` (`department_id`), `manager` (`manager_id`) — inherited by `Task`, `Issue`, `Feedback`, and `AdditionalNote`, giving `AccessScopeResolver` uniform scoping across all four diary types without duplication.

---

## 6. Relational Data Model & ERD (Zero-SQL / Liquibase YAML)

### 6.1 Entity-Relationship Diagram

```mermaid
erDiagram
    DEPARTMENTS ||--o{ USERS : "employs"
    DEPARTMENTS ||--o{ TASK_CATEGORIES : "scopes (V2)"
    USERS ||--o{ USERS : "manages (manager_id)"

    USERS ||--o{ TASKS : "owns (owner_id)"
    USERS ||--o{ ISSUES : "owns (owner_id)"
    USERS ||--o{ FEEDBACK : "owns (owner_id)"
    USERS ||--o{ ADDITIONAL_NOTES : "owns (owner_id)"

    TASK_CATEGORIES ||--o{ TASKS : "categorizes"
    ADDITIONAL_NOTES ||--o{ NOTE_TAGS : "has tags"

    DEPARTMENTS {
        uuid id PK
        varchar code UK
        varchar name UK
        boolean active
        timestamp created_at
    }

    TASK_CATEGORIES {
        uuid id PK
        varchar code UK
        varchar name
        uuid department_id FK "NULL = global (V1)"
        boolean active
        timestamp created_at
    }

    USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar name
        varchar role "PENDING|RECRUIT|MANAGER|ADMIN (V2: +EMAIL_VERIFICATION)"
        varchar account_status "ACTIVE|DISABLED"
        uuid department_id FK "nullable while PENDING"
        uuid manager_id FK "nullable"
        date start_date "nullable"
        timestamp tokens_valid_after "JWT revocation cutoff"
        bigint version "JPA @Version optimistic lock"
        timestamp created_at
        timestamp updated_at
    }

    TASKS {
        uuid id PK
        uuid owner_id FK
        date entry_date
        varchar title
        clob description
        uuid category_id FK
        varchar status "DRAFT|TODO|IN_PROGRESS|COMPLETED"
        varchar priority "LOW|MEDIUM|HIGH"
        uuid department_id FK "stamped on publish"
        uuid manager_id FK "stamped on publish"
        bigint version "JPA @Version optimistic lock"
        timestamp created_at
        timestamp updated_at
    }

    ISSUES {
        uuid id PK
        uuid owner_id FK
        date entry_date
        varchar title
        clob description
        varchar severity "LOW|MEDIUM|HIGH|CRITICAL"
        varchar status "DRAFT|OPEN|IN_PROGRESS|RESOLVED"
        clob resolution_notes "required when RESOLVED"
        uuid department_id FK "stamped on publish"
        uuid manager_id FK "stamped on publish"
        bigint version "JPA @Version optimistic lock"
        timestamp created_at
        timestamp updated_at
    }

    FEEDBACK {
        uuid id PK
        uuid owner_id FK
        date entry_date
        varchar subject
        varchar type "POSITIVE|SUGGESTION|CONCERN"
        clob details
        varchar status "DRAFT|SUBMITTED|CLOSED"
        uuid department_id FK "stamped on submit"
        uuid manager_id FK "stamped on submit"
        bigint version "JPA @Version optimistic lock"
        timestamp created_at
        timestamp updated_at
    }

    ADDITIONAL_NOTES {
        uuid id PK
        uuid owner_id FK
        date entry_date
        varchar title
        clob content
        varchar status "PRIVATE|SHARED_WITH_MANAGER|CLOSED"
        uuid department_id FK "stamped on share"
        uuid manager_id FK "stamped on share"
        bigint version "JPA @Version optimistic lock"
        timestamp created_at
        timestamp updated_at
    }

    NOTE_TAGS {
        uuid note_id PK,FK
        varchar tag PK "lowercase, max 30 chars"
    }
```

### 6.2 Portable Type Mapping (Liquibase YAML ↔ JPA)

To guarantee identical behavior across **H2**, **PostgreSQL**, and **MariaDB**:
- **Primary & Foreign Keys:** Liquibase `varchar(36)` (paired with `@JdbcTypeCode(SqlTypes.VARCHAR)` on `java.util.UUID` in Hibernate 6). Storing UUIDs as canonical 36-character strings avoids MariaDB/H2/Postgres binary-UUID collation and byte-order mismatches while keeping queries, logs, and Liquibase seed changelogs completely readable and portable.
- **Enums:** Stored as `varchar(32)` with `@Enumerated(EnumType.STRING)` (never ordinal, never DB-native `ENUM` types).
- **Long Text (`description`, `resolution_notes`, `details`, `content`):** Liquibase `clob` / `varchar(4000)` or `varchar(10000)` (avoiding `JSONB` or vendor text types). Specifically, `varchar(4000)` for `description`/`resolution_notes`/`details` and `clob` (with Hibernate `@Lob` or `length = 10000`) for `additional_notes.content` ensures portability across H2, PostgreSQL, and MariaDB.
- **Dates & Timestamps:** `date` → `java.time.LocalDate`; `timestamp` (UTC) → `java.time.Instant` (stored in UTC across all profiles).
- **Column Naming:** `entry_date` is used in the DB schema (exposed as `date` in JSON DTOs) to avoid reserved-word collisions with SQL `DATE`.

### 6.3 Indexing Strategy

All indexes are declared via Liquibase `<createIndex>` YAML elements:
- `users`: unique index on `email`; indexes on `(department_id, role, account_status)` and `(manager_id, account_status)` for fast Manager scoping, least-reports aggregation, and handover checks.
- `tasks`: indexes on `(owner_id, entry_date)`, `(manager_id, status, entry_date)`, `(department_id, status)`, and `(category_id)`.
- `issues`: indexes on `(owner_id, entry_date)`, `(manager_id, status, severity)`, and `(department_id, status)`.
- `feedback`: indexes on `(owner_id, entry_date)` and `(manager_id, status, type)`.
- `additional_notes`: indexes on `(owner_id, entry_date)` and `(manager_id, status)`.
- `note_tags`: composite primary key `(note_id, tag)` plus secondary index on `(tag)` for fast `GET /api/notes?tag=...` filtering and future V2 Dashboard Tag Cloud counts.

### 6.4 Database Portability Profiles

Switching databases requires zero Java or Liquibase changes:
- `application-dev.yml` (default for this exercise): `jdbc:h2:file:./data/onboarding-diary;MODE=STRICT;DATABASE_TO_LOWER=TRUE`
- `application-test.yml`: `jdbc:h2:mem:onboarding-diary-test;MODE=STRICT;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1`
- `application-postgres.yml`: `jdbc:postgresql://${DB_HOST}:${DB_PORT}/${DB_NAME}`
- `application-mariadb.yml`: `jdbc:mariadb://${DB_HOST}:${DB_PORT}/${DB_NAME}`

Spring JPA is configured with `spring.jpa.hibernate.ddl-auto=validate` in all profiles so Hibernate verifies entity mappings against Liquibase's schema on startup and never silently mutates tables.

> **Deployment Note — No Cross-Database Data Migration:** Database portability covers schema creation (Liquibase YAML) and application queries (Spring Data JPA). **Migrating existing data from one database engine to another (e.g., H2 → PostgreSQL or MariaDB → PostgreSQL) is not supported** — the target database engine must be decided before initial deployment.

### 6.5 Seed Data (Liquibase Changeset `002`)
- **Departments (8):** `ENGINEERING`, `PRODUCT`, `DESIGN`, `OPERATIONS`, `PEOPLE_HR`, `SALES`, `FINANCE`, `GENERAL`.
- **Task Categories (7 global, `department_id = NULL`):** `SETUP`, `TRAINING`, `DOCUMENTATION`, `MEETINGS`, `PROJECT`, `HR_ADMIN`, `OTHER`.
- **Initial Admin Account:** Seeded idempotently at startup via an `ApplicationRunner` (reading `APP_BOOTSTRAP_ADMIN_EMAIL` / `APP_BOOTSTRAP_ADMIN_PASSWORD` with safe dev defaults) if zero `ADMIN` users exist, so passwords are always BCrypt-hashed at runtime and never hardcoded in plaintext in changelogs.

---

## 7. Authentication, Session Revocation & Authorization

### 7.1 JWT Structure & DB-Backed Validation Flow

Every issued JWT contains:
- `sub`: `user.id` (UUID string)
- `iat`: Issued-at timestamp (epoch seconds)
- `iat_ms`: Issued-at epoch milliseconds (custom claim for sub-second precision against `tokens_valid_after`)
- `exp`: Expiration timestamp (default 24h, configurable via `app.jwt.expiration-ms`)
- `role`: Informational claim (authoritative `role` is always read from the DB on each request so Admin role changes take effect immediately)

```mermaid
sequenceDiagram
    participant C as Client (React)
    participant F as JwtAuthenticationFilter
    participant DB as UserRepository (DB)
    participant Ctrl as Controller / Service

    C->>F: HTTP Request + Authorization: Bearer <JWT>
    F->>F: Verify HMAC-SHA256 signature & exp
    alt Invalid / Expired Signature
        F-->>C: 401 Unauthorized (INVALID_TOKEN)
    else Valid Signature
        F->>DB: findById(sub)
        alt User missing OR account_status == DISABLED
            F-->>C: 401/403 (ACCOUNT_DISABLED / UNAUTHORIZED)
        else token.iat_ms < user.tokens_valid_after.toEpochMilli()
            F-->>C: 401 Unauthorized (SESSION_REVOKED)
        else Valid & Active
            F->>F: Populate SecurityContext with DB role & department_id
            F->>Ctrl: Dispatch request
            Ctrl-->>C: 200 / 201 / 204 Response
        end
    end
```

### 7.2 `tokens_valid_after` Revocation Rules

The `users.tokens_valid_after` (`Instant`, initialized to account `created_at`) acts as a per-user session validity watermark:
- **User-triggered revocation (`POST /api/account/revoke-sessions`):** Any authenticated user (including `PENDING`) can reset `tokens_valid_after = Instant.now()` from their Account page to immediately invalidate all existing JWTs across all devices/browsers.
- **Automatic revocation triggers:** `tokens_valid_after` is automatically set to `Instant.now()` on:
  1. `POST /api/auth/logout`
  2. `POST /api/account/change-password` (if the user stays logged in after password change, a fresh JWT issued *after* the new watermark is returned, or the client is prompted to re-login)
  3. `POST /api/admin/users/{id}/disable` (combined with `account_status = DISABLED`)
- **Millisecond precision:** Comparing the JWT's `iat_ms` against `user.tokens_valid_after.toEpochMilli()` (`iat_ms >= tokens_valid_after_ms`) eliminates the classic 1-second truncation bug where a token freshly issued in the same second as a reset could be falsely rejected.

### 7.3 Authorization & Privacy Enforcement

1. **URL-level Security (`SecurityFilterChain`):**
   - Public: `POST /api/auth/signup`, `POST /api/auth/login`, `GET /actuator/health`, `/swagger-ui/**`, `/v3/api-docs/**` (OpenAPI UI toggleable off in prod).
   - Authenticated (including `PENDING`): `/api/auth/logout`, `/api/account/**`.
   - Active roles only (`RECRUIT`, `MANAGER`, `ADMIN` — `PENDING` receives `403 Forbidden`): `/api/departments`, `/api/task-categories`, `/api/tasks/**`, `/api/issues/**`, `/api/feedback/**`, `/api/notes/**`, `/api/dashboard`, `/api/reports/**`.
   - `MANAGER` & `ADMIN` only: `/api/recruits`.
   - `ADMIN` only: `/api/admin/**`.
2. **Method-level & Domain Scoping (`AccessScopeResolver`):**
   - Every list, detail, dashboard, and report query builds a mandatory JPA `Specification` via a central `AccessScopeResolver`:
     - **`RECRUIT`:** `owner_id == currentUser.id` (sees own drafts/private + published/shared).
     - **`MANAGER`:** `manager_id == currentUser.id` **AND** `status NOT IN (DRAFT, PRIVATE)`.
     - **`ADMIN`:** `status NOT IN (DRAFT, PRIVATE)` (optionally filtered by `department_id` or `recruit_id`).
   - Single-record `GET /{entity}/{id}` applies the exact same scope predicate and returns `404 Not Found` if out of scope or `DRAFT`/`PRIVATE` to another user — preventing record-existence leakage.
   - Write operations (`POST`, `PATCH`, `DELETE`, `share`, `close`) require `RECRUIT` role **and** `entity.owner_id == currentUser.id`.
3. **V2 deltas (Section 21.4):** Public endpoints gain password-reset request/confirm; `EMAIL_VERIFICATION` joins `PENDING` in the restricted tier (`403 EMAIL_NOT_VERIFIED`); task scoping uses `assignee_id` instead of `owner_id`; task, comment, and acknowledge writes move from the single "`RECRUIT` + owner" rule to per-action policies (`TaskPermissionPolicy`, `CommentPermissionPolicy`).

---

## 8. Core Domain Workflows & Transaction Boundaries

### 8.1 Transactional API Rule (No Client-Side Orchestration)
- **Write endpoints:** Every REST API call that mutates database state invokes exactly one `@Transactional(rollbackFor = Exception.class)` service entry point.
- **Exception-driven commit/rollback semantics:**
  - **No exception escaping the transaction = commit.**
  - **All errors are handled through exceptions** (unchecked domain `RuntimeException` hierarchy — never error-code return values). Any exception that is not caught internally and escapes the `@Transactional` service boundary to the controller/global error handler **automatically rolls back the entire transaction** before `@RestControllerAdvice` serializes the HTTP error response to the client.
- **Optimistic locking (`@Version`):** `BaseEntity` defines `@Version private Long version` (`BIGINT NOT NULL DEFAULT 0`). Every response DTO returns `version`, and every mutating **`PATCH`** and state-transition **`POST`** (`POST /api/feedback/{id}/close`, `POST /api/notes/{id}/share`, `POST /api/notes/{id}/close`, `POST /api/admin/users/{id}/disable`, `POST /api/admin/users/{id}/enable`) requires the client's loaded `version` — the service verifies `request.version().equals(entity.getVersion())` before mutating (throwing `ConflictException("OPTIMISTIC_LOCK_CONFLICT")` on mismatch) and JPA enforces the atomic `WHERE id = ? AND version = ?` check on flush (`OptimisticLockingFailureException` → `409 Conflict` with rollback).
- **Read endpoints:** Query services use `@Transactional(readOnly = true)` for consistent snapshot reads without write overhead.
- **Atomic user-action endpoints (never split across multiple client calls):**
  - `POST /api/tasks` / `POST /api/issues` / `POST /api/feedback` — creating directly in a published state creates the record and stamps `department_id` & `manager_id` atomically.
  - `PATCH /api/issues/{id}` — updates fields, validates `resolution_notes`, and transitions to `RESOLVED` in one transaction.
  - `POST /api/notes/{id}/share` & `POST /api/notes/{id}/close` — validates state, stamps `department_id`/`manager_id` (on share), and transitions atomically.
  - `PATCH /api/admin/users/{id}` — updates role/department/manager, runs least-reports auto-assignment, executes optional `transfer_open_items`, and runs first-manager auto-claim in one transaction.
  - `POST /api/admin/users/{id}/disable` — validates replacement Manager, moves active recruits and all non-closed Tasks/Issues/Feedback/Notes, disables the account, and bumps `tokens_valid_after` in one transaction.
  - `POST /api/admin/users/{id}/enable` — re-enables the account and (if first active Manager in the department) auto-claims `manager_id IS NULL` active recruits and open records in one transaction.
  - `POST /api/account/change-password` — verifies current password, updates hash, bumps `tokens_valid_after`, and issues a fresh JWT in one transaction.

### 8.2 Centralized State-Machine Enforcement

Each domain entity delegates status transitions to a pure, unit-testable transition guard inside its enum/service:

| Entity | Allowed Transitions | Terminal / Read-Only State | Delete Allowed |
|---|---|---|---|
| **Task** | `DRAFT → TODO → IN_PROGRESS → COMPLETED` | `COMPLETED` | `DRAFT` only |
| **Issue** | `DRAFT → OPEN`, `OPEN → IN_PROGRESS \| RESOLVED`, `IN_PROGRESS → RESOLVED` | `RESOLVED` | `DRAFT` only |
| **Feedback** | `DRAFT → SUBMITTED → CLOSED` | `CLOSED` | `DRAFT` only |
| **Additional Note** | `PRIVATE → SHARED_WITH_MANAGER → CLOSED` | `CLOSED` | `PRIVATE` only |

- Any disallowed transition, edit to a terminal record, or delete of a non-`DRAFT`/non-`PRIVATE` record throws `DomainConflictException` → HTTP `409 Conflict`.
- Transitioning an Issue to `RESOLVED` without trimmed non-empty `resolution_notes` throws `ValidationException` → HTTP `400 Bad Request`.
- **Ownership & Stamping:** On creation, `owner_id = currentUser.id` (immutable). While `DRAFT`/`PRIVATE`, `department_id = NULL` and `manager_id = NULL`. On creation directly in a published state (`TODO`/`OPEN`/`SUBMITTED`) or on transition out of `DRAFT`/`PRIVATE`, the service stamps `department_id = owner.department_id` and `manager_id = owner.manager_id`.

### 8.3 Transactional Admin Workflows (`@Transactional`)

All multi-entity Admin operations execute inside a single ACID database transaction:

1. **Assign Role / Department / Manager (`PATCH /api/admin/users/{id}`):**
   - Last-Admin guard: rejects demoting the sole remaining `ACTIVE` `ADMIN` (`409 Conflict`).
   - Non-`PENDING` role requires a valid active `department_id`.
   - If `role == RECRUIT`:
     - If `manager_id` is supplied: validates target is `ACTIVE`, `role == MANAGER`, and `target.department_id == user.department_id`.
     - If `manager_id` is omitted: queries active Managers in that department ordered by `COUNT(active recruits)` ascending (`LEFT JOIN` via JPQL); picks the first Manager returned by the query (per ADR-04), or leaves `manager_id = NULL` if none exists.
     - If changing an existing Recruit's `manager_id` with `transfer_open_items == true`: bulk-updates `manager_id` on that recruit's non-closed published/shared Tasks (`TODO`, `IN_PROGRESS`), Issues (`OPEN`, `IN_PROGRESS`), Feedback (`SUBMITTED`), and Notes (`SHARED_WITH_MANAGER`). Closed/completed records stay anchored to the previous Manager.
   - **First Active Manager Auto-Claim:** Whenever a user becomes an `ACTIVE` `MANAGER` in a department (via role assignment or `enable`), if that department has `ACTIVE` recruits with `manager_id IS NULL`, the transaction assigns those recruits — and all of their non-closed published/shared records with `manager_id IS NULL` — to this Manager.

2. **Disable User with Manager Handover (`POST /api/admin/users/{id}/disable`):**
   - Last-Admin guard: rejects disabling the sole remaining `ACTIVE` `ADMIN` (`409 Conflict`).
   - If target is a `MANAGER`:
     - Checks whether any `ACTIVE` recruits or non-closed published/shared Tasks, Issues, Feedback, or Notes reference `manager_id == target.id`.
     - If any exist and `replacement_manager_id` is missing/invalid (must be a different `ACTIVE` `MANAGER` in the same `department_id`), returns `409 Conflict` with counts of blocking recruits and open records so the UI can prompt selection.
     - When a valid `replacement_manager_id` is provided, atomically updates all `ACTIVE` recruits and all non-closed published/shared Tasks, Issues, Feedback, and Notes from `target.id` → `replacement_manager_id`. Closed/completed records remain anchored to the disabled Manager.
   - Sets `account_status = DISABLED` and `tokens_valid_after = Instant.now()`.

---

## 9. REST API, OpenAPI & Error-Handling Design

### 9.1 OpenAPI 3.1 Contract
- Auto-generated via `springdoc-openapi` with Bearer JWT security scheme, grouped tags (`Auth`, `Account`, `Reference`, `Admin`, `Tasks`, `Issues`, `Feedback`, `Notes`, `Dashboard`, `Reports`), and `@Schema` descriptions on DTOs.
- All endpoints follow the logical contract in `doc/REQUIREMENTS.md` Section 6, plus:
  - `POST /api/account/revoke-sessions` — Resets `users.tokens_valid_after = now()` to invalidate all existing sessions for the current user.
  - `GET /api/recruits?q=&department_id=` (`MANAGER` & `ADMIN` only) — Scoped searchable recruit lookup (by name or email) returning `id`, `name`, `email`, `departmentId` (`MANAGER` sees currently assigned recruits plus any recruit with historical published/shared records stamped to that Manager; `ADMIN` sees all recruits).
  - `GET /api/admin/users/{id}/handover-summary` — Returns counts of active recruits and non-closed records for a Manager so the Admin disable modal can preview the handover before submitting.

### 9.1.0 Security & Bootstrap Configuration Defaults
- Environment variables / Spring properties:
  - `APP_JWT_SECRET` (`app.jwt.secret`) — HMAC-SHA256 signing secret (≥256-bit). Has a safe local-only default in `dev`/`test`; **required** via environment variable in `postgres`/`mariadb` production profiles.
  - `APP_JWT_EXPIRATION_MS` (`app.jwt.expiration-ms`) — Default `86400000` (24h).
  - `APP_BOOTSTRAP_ADMIN_EMAIL` (`app.bootstrap.admin.email`) — Default `admin@onboardingdiary.local` in `dev`; configurable via env var.
  - `APP_BOOTSTRAP_ADMIN_PASSWORD` (`app.bootstrap.admin.password`) — Default `Admin123!` in `dev` (BCrypt-hashed on first startup if the bootstrap Admin does not yet exist); **required** via environment variable in non-`dev` profiles.
  - V2 signup-domain and TOTP settings: see Section 15.8.

### 9.1.1 Pagination, Multi-Value Filtering & Search Contract (Controllers, Services, Repositories)
- **End-to-End Pagination:** Every list/table endpoint (`GET /api/tasks`, `GET /api/issues`, `GET /api/feedback`, `GET /api/notes`, `GET /api/admin/users`) supports Spring Data `Pageable` across Controller → Service → `JpaSpecificationExecutor` Repository (`findAll(Specification<T>, Pageable)`):
  - **Query parameters:** `page` (0-based, default `0`), `size` (default `20`, capped at max `100` to prevent unbounded queries), and `sort` (whitelisted fields per entity, e.g., `entryDate,desc` for diary logs and `createdAt,desc` for Manage Users).
  - **Standard `PageResponse<T>` JSON envelope:**
    ```json
    {
      "content": [],
      "page": 0,
      "size": 20,
      "totalElements": 42,
      "totalPages": 3,
      "first": true,
      "last": false
    }
    ```
  - **Multi-value enum filters & search:** List endpoints accept multi-value filter parameters (e.g., `?status=TODO,IN_PROGRESS&priority=HIGH,MEDIUM`, `?severity=HIGH,CRITICAL`, `?type=POSITIVE,CONCERN`, and `?role=PENDING,RECRUIT&account_status=ACTIVE&q=<name-or-email>` on Manage Users), composed via portable JPA `Specification` predicates (`IN` / case-insensitive `LIKE` on `lower(...)`).
  - **CSV Export Rule:** Inline CSV exports and `/reports` CSV downloads query the **full matching filtered dataset** (ignoring UI page boundaries, ordered consistently) so users never export a truncated single page.

### 9.2 Exception-Driven Error Handling & Unified Error Envelope (`@RestControllerAdvice`)

All domain, validation, authorization, and persistence errors are raised as exceptions (a compact `ApiException` unchecked `RuntimeException` hierarchy with `HttpStatus`, `code`, user-facing `message`, and optional field `details`). Services never swallow domain errors or return error flags — letting an exception propagate out of a `@Transactional(rollbackFor = Exception.class)` method guarantees transaction rollback before `GlobalExceptionHandler` (`@RestControllerAdvice`) translates it into the standard JSON error envelope (with a catch-all `500 Internal Server Error` handler that logs the stack trace server-side without leaking internals).

**Human-Readable Error Message Contract:** Every business-rule, validation, and state-machine exception **must** carry a clear, human-readable `error.message` (and field-level `details` where applicable) safe to display directly in the client UI (e.g., *"Completed tasks cannot be modified or reopened."* or *"Resolution notes are required when marking an issue as Resolved."*). This complements — rather than replaces — proactive client-side validation.

Every error response uses one consistent JSON shape:
```json
{
  "error": {
    "code": "CONFLICT_INVALID_TRANSITION",
    "message": "Completed tasks cannot be modified or reopened.",
    "details": [
      { "field": "status", "message": "Transition COMPLETED -> IN_PROGRESS is not allowed" }
    ]
  }
}
```

| HTTP Status | Typical Error Codes |
|---|---|
| `400 Bad Request` | `VALIDATION_ERROR` (Bean Validation, invalid date range `date_from > date_to`, missing `resolution_notes` on `RESOLVED`) |
| `401 Unauthorized` | `INVALID_CREDENTIALS`, `INVALID_TOKEN`, `SESSION_REVOKED` |
| `403 Forbidden` | `PENDING_ACCOUNT_RESTRICTED`, `ACCOUNT_DISABLED`, `FORBIDDEN_ROLE` |
| `404 Not Found` | `RESOURCE_NOT_FOUND` (also used for out-of-scope or private records) |
| `409 Conflict` | `DUPLICATE_EMAIL`, `INVALID_STATE_TRANSITION`, `DELETE_NOT_ALLOWED`, `RECORD_CLOSED`, `LAST_ADMIN_GUARD`, `MANAGER_HANDOVER_REQUIRED`, `OPTIMISTIC_LOCK_CONFLICT` |
| `500 Internal Server Error` | `INTERNAL_ERROR` (unexpected exception; transaction rolled back, details logged server-side only) |

---

## 10. Dashboard Aggregation & Report Export Pipeline

### 10.1 Dashboard Aggregation (`GET /api/dashboard`)
- Uses lightweight JPQL `COUNT` + `GROUP BY` aggregate queries scoped by `AccessScopeResolver` (never loading full entity lists into memory just to count):
  - Task totals, `COMPLETED / totalPublished` percentage, draft count (Recruit only), and counts by priority (`LOW`, `MEDIUM`, `HIGH`).
  - Open Issue count (`OPEN` + `IN_PROGRESS`) and breakdown by severity (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`).
  - Feedback and Additional Notes counts (with Recruit draft/private counts separated).
  - Recent entries feed (top N most recently updated records across all 4 categories, merged and sorted in memory).
  - Pending users count (returned for `ADMIN` only).
- **V2 deltas:** Pending, awaiting-verification, and unacknowledged-notification counts plus SMTP status move into a filter-independent `system` object (Section 16); task counts include `BLOCKED` (counted as published, not completed, in the completion %) and an `overdue` count (Section 21.3); priority/severity breakdowns feed the pie charts (Section 18) unchanged.

### 10.2 CSV Export Pipeline (`GET /api/reports/export`)
- **Presentation-layer design (no repository access):** `ReportController` calls the exact same Domain Services (`TaskService`, `IssueService`, `FeedbackService`, `NoteService`) used by the JSON endpoints to retrieve already-scoped Response DTOs, then passes those DTOs into the stateless `CsvReportWriter`. Privacy filtering (`DRAFT`/`PRIVATE` exclusion) and role scoping therefore have one single source of truth.
- Serves both the dedicated `/reports` screen (`TASKS`, `ISSUES`, `FEEDBACK`, `COMBINED`) and the inline **Export CSV** buttons on `/tasks`, `/issues`, `/feedback`, and `/notes` (accepting optional entity filters like `category_id`, `status`, `severity`, `type`, `tag` alongside `date_from`, `date_to`, `recruit_id`, `include_notes`, `include_drafts`).
- `include_drafts` is honored only for `RECRUIT` exports (ignored for `MANAGER`/`ADMIN`; `DRAFT`/`PRIVATE` records never appear in Manager/Admin exports).
- **CSV Writer (Apache Commons CSV):** UTF-8 with standard quoting, consistent headers (with `entry_type` column for `COMBINED`), and **CSV formula-injection neutralization** — any cell starting with `=`, `+`, `-`, `@`, `\t`, or `\r` is prefixed with a single quote (`'`) before serialization.
- **UI-to-CSV Column Parity & Full Content:** When exporting CSV from a client list/table screen (`/tasks`, `/issues`, `/feedback`, `/notes`), the exported CSV includes the **same columns shown in that UI table** (with full untruncated content for text columns such as `Description`, `Resolution Notes`, `Details`, and `Content`, while the UI table displays compact truncated previews with full-text hover tooltips and full content on the Detail Page) and exports **all matching rows across all pages** (ignoring UI pagination).
- Sets `Content-Type: text/csv; charset=UTF-8` and `Content-Disposition: attachment; filename="onboarding-<type>-<from>-to-<to>.csv"`.
- *(No server-side PDF writer. V3's only PDF, the Recruit Progress Summary, is produced by browser print of the page — ADR-36, Section 23.9. A server writer can still plug into this Export Engine later without touching Domain Services.)*

---

## 11. Frontend Architecture (React + TypeScript + MUI)

- **State Management Split:**
  - *Server state:* **TanStack Query** (`useQuery` / `useMutation`) with structured query keys (`['tasks', filters]`, `['dashboard', scope]`, `['admin-users', filters]`) and targeted invalidation on mutations.
  - *Auth/session state:* Lightweight `AuthContext` backed by `GET /api/account/me` on boot.
  - *Form state:* **React Hook Form + Zod** schemas enforcing required/non-empty text fields (no artificial minimum lengths), max lengths, tag normalization (up to 20 lowercase deduplicated tags ≤ 30 chars), and conditional `resolution_notes` when `status === 'RESOLVED'`.
- **Proactive Client-Side Validation + Server Message Surfacing:** Forms validate client-side via **React Hook Form + Zod** (and disable/hide impossible actions such as deleting published items or invalid state transitions) for immediate UX feedback *before* calling the server. Whenever the server still rejects a request (e.g., race condition, `OPTIMISTIC_LOCK_CONFLICT`, or business-rule violation), the UI renders the server's human-readable `error.message` (and field-level `details`) directly in inline alerts/snackbars.
- **HTTP & Error Handling:** Centralized Axios instance attaches `Authorization: Bearer <token>`, parses the standard `{ error: { code, message, details } }` envelope, and automatically clears auth state + redirects to `/login` on `401` (`SESSION_REVOKED` / `INVALID_TOKEN`) or `403` (`ACCOUNT_DISABLED`).
- **Route Guards:**
  - `PublicOnlyRoute`: `/login`, `/signup` (redirects authenticated users to `/account` if `PENDING`, else `/dashboard`).
  - `AuthenticatedRoute`: `/account` (accessible to all authenticated roles, including `PENDING`).
  - `ActiveRoleRoute`: `/dashboard`, `/tasks`, `/issues`, `/feedback`, `/notes`, `/reports` (redirects `PENDING` to `/account` with status banner).
  - `AdminRoute`: `/admin/users` (redirects non-`ADMIN` to `/dashboard`).
- **One-Way Action UX:** Explicit confirmation dialogs (never toggle switches) for first-time publish out of `DRAFT`, Note **Share with Manager**, Feedback/Note **Close**, and Admin **Disable Manager** handover.

---

## 12. Testing & Quality Strategy

### 12.1 Tooling
- **Backend:** **JUnit 5** + **Mockito** + **AssertJ** (unit tests), **`@WebMvcTest` + `MockMvc`** (controller/security/validation slices), **`@DataJpaTest`** (repository & JPA `Specification` queries on in-memory H2), **`@SpringBootTest`** (end-to-end API & transaction tests on in-memory H2), and **JaCoCo** for coverage reporting.
- **Frontend:** **Vitest** + **React Testing Library** (`@testing-library/react`, `@testing-library/user-event`, `@testing-library/jest-dom`) + **MSW (Mock Service Worker)** for deterministic API mocking.

### 12.2 Comprehensive Test Coverage Policy & Critical Invariant Matrix
Automated tests (unit, slice, and integration on backend; component, form, guard, and MSW-backed flow tests on frontend) **must be generated for every requirement (`US-01`–`US-28`), edge case, guard condition, and invalid-input path**, including:
1. **All functional requirements & happy paths:** Every V1 user story, CRUD flow, filter combination, Dashboard aggregation (priority & severity counts, completion %, recent entries), and CSV report export.
2. **Invalid data & boundary inputs:** Blank/whitespace-only required text fields, max-length overflows, malformed emails, weak/identical passwords, invalid UUIDs/enums, `date_from > date_to`, >20 note tags or >30-char tags, tag deduplication/lowercasing, and missing `resolution_notes` when resolving an Issue.
3. **Guard conditions & authorization:** `PENDING` lockout on non-account endpoints, `DISABLED` account rejection, cross-user ownership checks, Last-Admin demote/disable guard, and `DRAFT`/`PRIVATE` privacy isolation across list, detail (`404`), dashboard, and CSV export.
4. **JWT & `tokens_valid_after` revocation:** User-triggered session revocation, password change, logout, and Admin disablement immediately rejecting prior tokens (including same-second millisecond-precision edge cases).
5. **State machines & optimistic locking:** Every allowed transition succeeds; every disallowed transition, terminal-state edit, published/shared delete, and stale/missing `version` on `PATCH` returns `409 Conflict` with a human-readable `error.message` and rolls back the transaction.
6. **Manager lifecycle & transactional rollback atomicity:** Least-reports auto-assignment, first-manager auto-claim of `manager_id IS NULL` recruits/records, `transfer_open_items` toggle, Manager disable handover (moving active recruits + non-closed records while preserving closed/completed history), and verified DB rollback when any exception occurs mid-transaction.
7. **Export integrity:** Valid CSV generation matching UI table columns, date-range validation, and CSV formula-injection neutralization (`=`, `+`, `-`, `@`, `\t`, `\r`).

---

## 13. Extensibility Seams for V2 & V3

| Future Scope | How V1 Architecture Accommodates It Cleanly |
|---|---|
| **V2: Task ↔ Issue M:N Linking & `BLOCKED` State** | Add Liquibase changeset creating `task_issue_links(task_id, issue_id)` + add `BLOCKED` to `TaskStatus` transition map + link/unlink service hooks (Section 20). |
| **V2: Self-Signup Toggle & Email Verification** | Email verification is refined in Section 16: configuration-driven (no `system_settings` table), `EMAIL_VERIFICATION` role value, `email_verifications` and `admin_notifications` tables, and a Spring Mail adapter. The self-signup toggle and Admin user creation (backlog A.1) are dropped. |
| **V2: Allowed Signup Email Domains** | Configuration property validated in `AuthService.signup()` — see Section 15. |
| **V2: TOTP 2FA (Per-Role Policy, Single Device + Recovery Codes)** | Add `user_totp`, `user_recovery_codes`, and `mfa_challenges` tables + pre-auth MFA step in `AuthService` without changing the JWT filter contract — see Section 15. |
| **V2: Per-Department Task Categories** | `task_categories.department_id` already exists (nullable = global in V1); Admin CRUD, deactivation, and selectable-category rules are specified in Section 19. |
| **V3: Dashboard Tag Cloud & Multi-Tag Filtering** | Normalized `note_tags(note_id, tag)` with index on `tag` directly supports `GROUP BY tag` frequency queries scoped by `AccessScopeResolver`; V3 adds `task_tags` / `issue_tags` the same way (Section 23). |
| **V2: Comments, Audit Log & Additional Reports** | Modular `report/` writer registry and UUID PKs allow adding new report types, `comments`, and `audit_events` tables cleanly. |
| **Not in scope (possible future): Voluntary Recruit/Manager Department Transfers** | Record-level `department_id` and `manager_id` stamping on all published/shared records is already in place from V1, keeping historical ownership and reporting intact. |

---

## 14. Security Hardening & Known Tradeoffs

- **Security:** BCrypt password hashing; generic login failure messages (no user enumeration); strict CORS restricted to configured frontend origin; JWT signing secret loaded from environment variable (`APP_JWT_SECRET`, minimum 256-bit); input validation on all DTOs; CSV formula neutralization; React JSX escaping against XSS.
- **Caching Policy (No Redis / External Cache):** No Redis or external cache service is used in V1. Spring Boot's built-in in-process caching (`@EnableCaching` / `@Cacheable`) is applied only where it improves performance without risking stale data — primarily read-only master data (`departments`, `task_categories`, with `@CacheEvict` hooks when V2 adds Admin CRUD). Mutable user security fields (`account_status`, `tokens_valid_after`, `role`) and diary entries remain DB-authoritative.
- **Tradeoff — DB lookup per authenticated request:** Validating `account_status` and `tokens_valid_after` against the database on every request adds one indexed PK lookup (`users.id`) per API call. At onboarding-diary scale this takes <1 ms and completely eliminates stale-token risk and Redis infrastructure.
- **Tradeoff — H2 file database in `dev`:** H2 is single-process and unsuitable for multi-instance production deployments. It is used strictly to minimize resource consumption for this exercise; switching to PostgreSQL or MariaDB is a configuration-only profile swap.

---

## 15. V2 Architecture — Allowed Signup Domains & TOTP Two-Factor Authentication

**Status:** Draft — under refinement for V2. Implements `doc/REQUIREMENTS.md` Section 11 (US-29 – US-39).

### 15.1 Architecture Decisions (V2)

| ADR | Decision | Rationale & Tradeoffs |
|---|---|---|
| **ADR-11** | **Security policies are deployment configuration, not Admin settings** | Single-tenant system: per-role TOTP policies, issuer title, and allowed signup domains are bound once at startup from a validated `@ConfigurationProperties("app.security")` class. No `system_settings` table or Admin settings UI is needed. Changing a value requires a restart; invalid values fail startup. |
| **ADR-12** | **DB-backed login challenges; JWT issued only after the second factor** | A correct password with TOTP required returns an opaque, single-use challenge token (256-bit random, stored only as a SHA-256 hash in `mfa_challenges`) carrying expiry and failed-attempt counters. No Redis is introduced (ADR-10), and the `JwtAuthenticationFilter` contract is unchanged because a JWT never exists before both factors succeed. |
| **ADR-13** | **One authenticator per user; secrets encrypted, recovery codes hashed** | One `user_totp` row per user keeps enrollment, change-device, and reset logic simple. TOTP secrets must be recoverable to verify codes, so they are encrypted with AES-256-GCM using `APP_SECURITY_TOTP_ENCRYPTION_KEY`; recovery codes are only compared, so they are BCrypt-hashed like passwords. |
| **ADR-14** | **Enforcement at signup/login only** | Effective policy is computed per request for display and step-up, but mandatory enrollment is enforced only when a session is created. Role or configuration changes never revoke sessions on their own; the policy applies at each user's next login. |

### 15.2 Components (Package-by-Layer)

| Layer | Component | Responsibility |
|---|---|---|
| `config/` | `SecurityPolicyProperties` | `@Validated` binding of `app.security.signup.*` and `app.security.totp.*`; normalizes domains (trim, lowercase, drop empties) and rejects `*`, `@`, whitespace, unknown policy values, blank issuer, or a missing/invalid encryption key in `postgres`/`mariadb` profiles. |
| `config/` | `TotpResetRunner` | `ApplicationRunner` for `APP_SECURITY_TOTP_RESET_EMAIL`: deletes the user's `user_totp` and `user_recovery_codes` rows, bumps `tokens_valid_after`, logs `WARN`; logs a warning and continues if the email is unknown. |
| `security/` | `TotpPolicyResolver` | Computes the effective policy for a user (Section 15.4). |
| `security/` | `TotpCodeVerifier` | In-house RFC 6238 generation/verification (SHA-1, 6 digits, 30 s, ±1 step) using JDK `javax.crypto.Mac` (`HmacSHA1`) and constant-time comparison (`MessageDigest.isEqual`) — no third-party TOTP library; Base32 secrets via Apache Commons Codec. Unit-tested against the RFC 6238 Appendix B test vectors. Returns the matched time step for replay protection. |
| `security/` | `SecretCipher` | AES-256-GCM encrypt/decrypt of TOTP secrets with a random 96-bit IV per value (`base64(iv ‖ ciphertext ‖ tag)`). |
| `service/` | `AuthService` (extended) | Signup domain check (before duplicate-email check), login result `AUTHENTICATED` / `TOTP_REQUIRED` / `ENROLLMENT_REQUIRED`, second-step verify and forced-enrollment flows. |
| `service/` | `MfaChallengeService` | Issues, validates, counts failures on, and consumes login challenges; expired rows are removed by `ExpiredDataPurgeJob` (Section 21.2). |
| `service/` | `TwoFactorService` | Account enrollment, device change, unenroll, recovery-code regeneration, and the shared step-up check used by `AccountService.changePassword` and Admin re-authentication. |
| `service/` | `RecoveryCodeService` | Generates 10 codes (`XXXXX-XXXXX`, Crockford Base32, ~50 bits each), BCrypt-hashes them, verifies and marks a code used. |
| `service/` | `AdminUserService` (extended) | `resetTwoFactor(targetId, adminVerification)`. |
| `controller/` | `AuthController` (extended), `AccountTwoFactorController`, `AdminUserController` (extended) | HTTP binding for the endpoints in `doc/REQUIREMENTS.md` Section 11.5. |
| Frontend `features/auth/` | `TotpVerifyStep`, `ForcedEnrollmentPage` (`/login/enroll`) | Second login step and forced enrollment; challenge token kept in memory only (never `localStorage`). |
| Frontend `features/account/` | `TwoFactorCard`, `EnrollTotpDialog`, `ChangeDeviceDialog`, `RecoveryCodesDialog` | Account page 2FA management; QR rendered client-side from `otpauth_uri` (e.g. `qrcode.react`) with the manual key shown beside it. |
| Frontend `features/admin/` | `ResetTwoFactorDialog` | Confirmation with Admin re-authentication field (code / recovery code / password, based on the Admin's own enrollment). |
| Frontend `components/` | `VerificationCodeField` | Shared 6-digit code input with **Use a recovery code** toggle. |

### 15.3 Data Model (Liquibase `010-create-two-factor.yaml`)

No existing table changes. Three new tables, all portable YAML (ADR-03) with UUID keys (ADR-04):

```mermaid
erDiagram
    USERS ||--o| USER_TOTP : "enrolls (0..1)"
    USERS ||--o{ USER_RECOVERY_CODES : "holds"
    USERS ||--o{ MFA_CHALLENGES : "signs in via"

    USER_TOTP {
        uuid id PK
        uuid user_id FK,UK
        varchar secret_encrypted "AES-256-GCM"
        timestamp enrolled_at
        bigint last_used_step "replay protection"
        varchar pending_secret_encrypted "nullable: device-change / account enrollment setup"
        timestamp pending_expires_at "nullable: setup expires after 10 min"
        int step_up_failures "consecutive failures on authenticated actions"
        bigint version "JPA @Version"
        timestamp created_at
        timestamp updated_at
    }

    USER_RECOVERY_CODES {
        uuid id PK
        uuid user_id FK
        varchar code_hash "BCrypt"
        timestamp used_at "nullable"
        timestamp created_at
    }

    MFA_CHALLENGES {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK "SHA-256 of challenge token"
        varchar purpose "LOGIN_VERIFY|FORCED_ENROLLMENT|PASSWORD_CHANGE (Section 17)"
        varchar pending_secret_encrypted "nullable: forced enrollment setup"
        int failed_attempts
        timestamp expires_at
        timestamp consumed_at "nullable"
        timestamp created_at
    }
```

- **Account enrollment before confirmation:** For a user without an enrollment, `enrollment/start` creates a `user_totp` row with only `pending_secret_encrypted` set (`secret_encrypted` and `enrolled_at` null); "enrolled" means `enrolled_at IS NOT NULL`. Confirm moves the pending secret into `secret_encrypted`.
- **Indexes:** `user_totp.user_id` (unique), `user_recovery_codes.user_id`, `mfa_challenges.token_hash` (unique), `mfa_challenges.expires_at` (purge).
- **Cascade:** Rows are deleted with the user (`onDelete: CASCADE` in the changeset); V1 has no user deletion, so this only matters for future use.

### 15.4 Effective Policy Resolution

```text
effectivePolicy(user):
  ADMIN   -> props.totp.policy.admin
  MANAGER -> props.totp.policy.manager
  RECRUIT -> props.totp.policy.recruit
  PENDING -> OPTIONAL      if all three == OPTIONAL
             MANDATORY     if all three == MANDATORY
             NOT_AVAILABLE otherwise
active(user) = enrolled(user) && effectivePolicy(user) != NOT_AVAILABLE   // dormant enrollments are ignored
```

### 15.5 Login & Signup Sequence

```mermaid
sequenceDiagram
    participant C as Client (React)
    participant A as AuthController / AuthService
    participant M as MfaChallengeService
    participant T as TwoFactorService
    participant J as JwtService

    C->>A: POST /api/auth/login (email, password)
    A->>A: Verify password & account_status (V1 rules)
    alt active(user)
        A->>M: issue(user, LOGIN_VERIFY)
        A-->>C: 200 { status: TOTP_REQUIRED, challenge_token }
        C->>A: POST /api/auth/login/verify (challenge_token, code | recovery_code)
        A->>M: validate (not expired / consumed / locked)
        A->>T: verify code (step > last_used_step) or recovery code
        alt invalid
            A->>M: failed_attempts + 1 (invalidate at 5)
            A-->>C: 401 TOTP_CODE_INVALID
        else valid
            A->>M: consume
            A->>J: issue JWT
            A-->>C: 200 { status: AUTHENTICATED, token, user }
        end
    else effectivePolicy == MANDATORY and not enrolled
        A->>M: issue(user, FORCED_ENROLLMENT)
        A-->>C: 200 { status: ENROLLMENT_REQUIRED, challenge_token }
        C->>A: POST /api/auth/login/enrollment/start
        A-->>C: otpauth_uri, manual_key (pending secret stored on challenge)
        C->>A: POST /api/auth/login/enrollment/confirm (code)
        A->>T: create user_totp + 10 recovery codes
        A->>M: consume
        A->>J: issue JWT
        A-->>C: 200 { status: AUTHENTICATED, token, user, recovery_codes }
    else otherwise
        A->>J: issue JWT
        A-->>C: 200 { status: AUTHENTICATED, token, user }
    end
```

Signup follows the same branch logic after creating the `PENDING` user: it returns `ENROLLMENT_REQUIRED` when the `PENDING` effective policy is `MANDATORY`, otherwise `AUTHENTICATED` as in V1.

### 15.6 Transactions, Concurrency & Replay Protection

- Every endpoint is one `@Transactional` service call (ADR-08); e.g. enrollment confirm atomically writes `user_totp`, inserts 10 recovery codes, consumes the challenge (or clears the pending secret), bumps `tokens_valid_after`, and issues the JWT.
- **Replay protection:** Accepting a TOTP code runs a portable JPQL conditional update `UPDATE UserTotp t SET t.lastUsedStep = :step WHERE t.id = :id AND t.lastUsedStep < :step`; zero rows updated means the code was already used (or an older step), so two concurrent requests with the same code cannot both succeed.
- **Challenge attempts:** `failed_attempts` is incremented with a conditional update (`WHERE failed_attempts < 5 AND consumed_at IS NULL`); consumption uses `WHERE consumed_at IS NULL` so a challenge is single-use under concurrency.
- **Recovery codes:** A code is consumed with `UPDATE ... SET used_at = :now WHERE id = :id AND used_at IS NULL`.
- **Step-up failures:** `user_totp.step_up_failures` increments on each wrong code for authenticated actions; at 5 the service bumps `tokens_valid_after` (returning `401 SESSION_REVOKED`) and resets the counter; any success resets it.
- **Session revocation:** Enrollment, device change, unenroll, and Admin reset bump `tokens_valid_after` (Section 7.2); the acting user gets a fresh JWT in the same transaction (Admin reset revokes only the target).

### 15.7 Security Filter Chain Changes

- **Public (no JWT):** `POST /api/auth/login/verify` and `POST /api/auth/login/enrollment/**` — authorized solely by a valid challenge token.
- **Authenticated, including `PENDING`:** `/api/account/totp/**` (service returns `403 TOTP_NOT_AVAILABLE` when the effective policy is `NOT_AVAILABLE`).
- **`ADMIN` only:** `POST /api/admin/users/{id}/totp/reset`.
- `JwtAuthenticationFilter` is unchanged.

### 15.8 Configuration Defaults

Extends Section 9.1.0; full table in `doc/REQUIREMENTS.md` Section 11.1:
- `APP_SECURITY_SIGNUP_ALLOWED_EMAIL_DOMAINS` — empty (any domain).
- `APP_SECURITY_TOTP_POLICY_ADMIN` / `_MANAGER` / `_RECRUIT` — `OPTIONAL`.
- `APP_SECURITY_TOTP_ISSUER` — `Onboarding-Diary`.
- `APP_SECURITY_TOTP_ENCRYPTION_KEY` — local-only default in `dev`/`test`; **required** in `postgres`/`mariadb` profiles.
- `APP_SECURITY_TOTP_RESET_EMAIL` — empty.
- Fixed values (not configurable in V2): challenge TTL 5 min, 5 attempts per challenge, 5 step-up failures, setup expiry 10 min, 10 recovery codes, ±1 time step.

### 15.9 Error Mapping

New `ApiException` codes from `doc/REQUIREMENTS.md` Section 11.6 are mapped by `GlobalExceptionHandler` with human-readable messages. Step-up failures on authenticated actions use `400 VERIFICATION_FAILED` (not `401`) so the client's automatic logout on `401` only happens when the session is actually revoked.

### 15.10 Testing Focus (Extends Section 12.2)

1. **Configuration:** Default binding; invalid policy, wildcard/`@` domains, blank issuer, and missing production encryption key fail startup.
2. **Domain allowlist:** Exact/case-insensitive match, subdomain rejection, empty list allows all, check precedes duplicate-email check, existing accounts and login unaffected.
3. **Policy matrix:** Every role × policy combination at signup and login, including the `PENDING` all-optional / all-mandatory / mixed rules and dormant enrollments under `NOT_AVAILABLE`.
4. **Challenge security:** Expiry, 5-attempt lockout, single use, and no JWT before the second factor.
5. **Replay & recovery codes:** Same-step reuse rejected (including concurrent requests), recovery code single use, regeneration invalidates old codes.
6. **Step-up:** Change password, device change, regenerate, unenroll, and Admin re-authentication (TOTP vs password); 5 failures revoke sessions.
7. **Admin & ops reset:** Session revocation of the target, self-reset rejection, mandatory re-enrollment at next login, idempotent startup reset.
8. **Frontend:** Login second step, forced enrollment flow, Account 2FA card states per policy, Reset 2FA dialog (MSW-backed).

### 15.11 Known Tradeoffs (V2)

- **Next-login enforcement:** A user whose policy becomes `MANDATORY` keeps their current session until it expires (default 24 h) or is revoked.
- **Encryption-key rotation:** Not supported in V2; changing `APP_SECURITY_TOTP_ENCRYPTION_KEY` makes existing secrets unreadable, so all enrolled users must be reset.
- **SHA-1 TOTP:** Used for compatibility with common authenticator apps; this is the RFC 6238 default and is considered acceptable for HMAC-based OTP.
- **Recovery-code verification cost:** Checking a recovery code compares against up to 10 BCrypt hashes; acceptable for a rare recovery path.
- **`PENDING` mixed policies:** When role policies differ, `PENDING` users cannot enroll until a role is assigned, by design (Section 15.4).

---

## 16. V2 Architecture — Email Verification, SMTP Monitoring & Admin Notifications

**Status:** Draft — under refinement for V2. Implements `doc/REQUIREMENTS.md` Sections 11.7 – 11.11 (US-40 – US-48).

### 16.1 Architecture Decisions (V2)

| ADR | Decision | Rationale & Tradeoffs |
|---|---|---|
| **ADR-15** | **`EMAIL_VERIFICATION` is a `UserRole` value before `PENDING`** | Reuses the single lifecycle field and the existing role-gate machinery: `@PreAuthorize` rules that already exclude `PENDING` also exclude `EMAIL_VERIFICATION`. `account_status` stays orthogonal. `users.role` is a `VARCHAR`, so no column change is needed. |
| **ADR-16** | **Verification needs a signed-in session, the link token, *and* the password** | The token proves control of the mailbox; the session and the re-entered password (BCrypt-checked) prove knowledge of that account's password, so a left-open session alone cannot verify. A link only works for the account it was issued to, so a third party cannot activate an address they do not own. Tokens are 256-bit random values stored only as SHA-256 hashes (same pattern as ADR-12). |
| **ADR-17** | **Email is sent inside the signup transaction; failure rolls back** | `JavaMailSender.send` runs before commit. An SMTP exception becomes `503 EMAIL_DELIVERY_FAILED`, so no account exists without a sent link. A slow SMTP server lengthens the signup transaction; connect and read timeouts are capped at 30 s, and concurrent sends are bounded by ADR-23. |
| **ADR-18** | **Admin notifications persist in their own transaction** | `AdminNotificationService.record` uses `Propagation.REQUIRES_NEW`, so the failure record commits even though the surrounding signup rolls back. The notification table is generic (`type` + `description`) so later V2/V3 sources add enum values, not tables. |
| **ADR-19** | **SMTP health state is in-process; notifications are durable** | A `@Scheduled` monitor keeps the latest check result in memory (single application instance, ADR-10 — no Redis) and writes a notification only on a change to failed. A restart re-checks at startup, so lost in-memory state is rebuilt within seconds. Single-instance assumption: ADR-25. |

### 16.2 Components (Package-by-Layer)

| Layer | Component | Responsibility |
|---|---|---|
| `config/` | `MailProperties` | `@Validated` binding of `app.mail.*` and `app.public-base-url`; derives the port from `security` when unset; when `app.mail.host` is set (SMTP configured), requires username, password, from address, and an absolute base URL; `app.security.email-verification.enabled=true` without SMTP configured fails startup. |
| `config/` | `MailConfig` | Builds a `JavaMailSenderImpl` (`spring-boot-starter-mail`): `SSL` → `mail.smtp.ssl.enable`, `STARTTLS` → `mail.smtp.starttls.enable` + `starttls.required`, `NONE` → plain; 30 s connect/read/write timeouts. Only created when SMTP is configured. |
| `service/` | `EmailVerificationService` | Issues/rotates tokens, sends the email via `VerificationMailer`, enforces resend limits, and verifies (`token` hash + caller ID); expired accounts are removed by `ExpiredDataPurgeJob` (Section 21.2). |
| `service/` | `VerificationMailer` | Renders the plain-text + HTML verification email (link, sender name, expiry time) and maps `MailException` to `ApiException(503, EMAIL_DELIVERY_FAILED)` after recording a notification. |
| `service/` | `SmtpHealthMonitor` | Runs `JavaMailSenderImpl.testConnection()` on `ApplicationReadyEvent` and every `app.mail.health-check-interval` (`fixedDelayString`); holds `SmtpStatus(status, lastCheckedAt, message)`; records `SMTP_CONNECTIVITY_FAILURE` on `UNKNOWN`/`OK` → `FAILED`. Exceptions never propagate, so startup is never blocked. |
| `service/` | `AdminNotificationService` | `record` (`REQUIRES_NEW`), paginated list, acknowledge, acknowledge all, delete, and unacknowledged count. |
| `service/` | `AuthService`, `AdminUserService`, `DashboardService` (extended) | Signup branch to `EMAIL_VERIFICATION`; role assignment guard and delete of unverified accounts; Admin dashboard `system` object (pending, awaiting-verification and unacknowledged-notification counts, `smtp_status`) computed without the `recruit_id` / `department_id` scope predicates. |
| `controller/` | `AccountController`, `AdminUserController` (extended), `AdminNotificationController` | HTTP binding for `doc/REQUIREMENTS.md` Section 11.10. |
| Frontend `features/auth/` | `VerifyEmailPage` (`/verify-email`) | Protected route: redirects to `/login?returnTo=…` when signed out, asks for the password, posts token + password, then routes to `/account` or forced TOTP enrollment. |
| Frontend `features/account/` | `EmailVerificationBanner` | Expiry time and **Resend verification email** with cooldown display. |
| Frontend `features/admin/` | `NotificationsPage` (`/admin/notifications`), `DeleteUnverifiedUserDialog`, dashboard `SystemCountersRow` (`SmtpWarningBanner` + count cards, rendered above `DashboardFilterBar`) | Admin UI for Sections 11.7.4 – 11.8; nav badge uses the dashboard count query. |
| Frontend `routes/` | `RoleGate` (extended) | `EMAIL_VERIFICATION` may only reach `/account` and `/verify-email`. |

### 16.3 Data Model (Liquibase `009-create-admin-notifications.yaml`, `011-create-email-verification.yaml`)

`users` is unchanged (`role` gains the value `EMAIL_VERIFICATION`). Two new tables — `admin_notifications` ships first in `009` (phase 1, Section 21.5) and `email_verifications` in `011` — portable YAML (ADR-03) with UUID keys (ADR-04):

```mermaid
erDiagram
    users ||--o| email_verifications : "has (while unverified)"
    users ||--o{ admin_notifications : "acknowledges"

    email_verifications {
        uuid user_id PK "FK users.id, ON DELETE CASCADE"
        varchar token_hash "SHA-256 hex, unique, nullable (null = invalidated)"
        timestamp expires_at "signup time + 24 h; never extended"
        timestamp last_sent_at
        int failed_password_attempts "reset on resend; 5 invalidates token"
        int sends_today
        date sends_day "UTC day for sends_today"
        bigint version
    }

    admin_notifications {
        uuid id PK
        varchar type "EMAIL_DELIVERY_FAILURE|SMTP_CONNECTIVITY_FAILURE"
        varchar description "max 1000, human readable"
        timestamp created_at "indexed"
        timestamp acknowledged_at "nullable, indexed"
        uuid acknowledged_by "FK users.id, nullable, ON DELETE SET NULL"
        bigint version
    }
```

- **Purge:** `ExpiredDataPurgeJob` (every `app.cleanup.interval`, Section 21.2) deletes `users` rows with `role = EMAIL_VERIFICATION` whose `email_verifications.expires_at < now` (cascade removes the verification row). Those accounts own no diary data.
- **Verification:** Consumes (deletes) the `email_verifications` row, sets `role = PENDING`, and bumps `tokens_valid_after` in one transaction; `@Version` on both rows serializes a concurrent resend and verify.
- **Notification descriptions** are built from fixed templates (recipient email, SMTP host:port, exception class/short message); credentials and stack traces are never stored or logged.

### 16.4 Signup & Verification Sequence

```mermaid
sequenceDiagram
    actor U as User
    participant FE as Frontend
    participant API as AuthService / EmailVerificationService
    participant DB as Database
    participant SMTP as SMTP Server
    participant N as AdminNotificationService

    U->>FE: Sign up
    FE->>API: POST /api/auth/signup
    API->>DB: Insert user (EMAIL_VERIFICATION) + email_verifications
    API->>SMTP: Send verification email
    alt SMTP failure
        API->>N: record(EMAIL_DELIVERY_FAILURE) [REQUIRES_NEW, commits]
        API-->>FE: 503 EMAIL_DELIVERY_FAILED (signup rolled back)
    else Sent
        API->>DB: Commit
        API-->>FE: 201 + JWT (role EMAIL_VERIFICATION) → /account banner
    end
    U->>FE: Open link /verify-email?token=…
    FE->>FE: Not signed in → /login?returnTo=… → sign in
    U->>FE: Enter password
    FE->>API: POST /api/account/verify-email {token, password}
    API->>DB: Match SHA-256(token) AND user_id = caller, not expired
    API->>API: BCrypt check password (wrong → attempts+1; 5 → clear token_hash)
    API->>DB: role = PENDING, delete row, bump tokens_valid_after
    API-->>FE: AUTHENTICATED (new JWT) or ENROLLMENT_REQUIRED (TOTP)
```

### 16.5 Security Filter Chain & Authorization Changes

- `EMAIL_VERIFICATION` callers may only reach `GET`/`PATCH /api/account/me`, `POST /api/account/verify-email`, `POST /api/account/resend-verification`, and `POST /api/auth/logout`. The `SecurityFilterChain` (Section 7.3) adds this allowlist ahead of the existing `/api/account/**` rule; every other endpoint returns `403 EMAIL_NOT_VERIFIED` via the access-denied handler (mirrors the V1 `PENDING` gate).
- `PATCH /api/admin/users/{id}` rejects targets in `EMAIL_VERIFICATION` and rejects `EMAIL_VERIFICATION` as a requested role.
- `TotpPolicyResolver` returns `NOT_AVAILABLE` for `EMAIL_VERIFICATION`.
- Resend limits are checked against `email_verifications` under a pessimistic row lock (`SELECT … FOR UPDATE`) so concurrent clicks cannot exceed them.

### 16.6 Configuration Defaults

Full table in `doc/REQUIREMENTS.md` Section 11.1:
- `APP_SECURITY_EMAIL_VERIFICATION_ENABLED` — `false`.
- `APP_MAIL_SECURITY` — `STARTTLS`; `APP_MAIL_PORT` — derived (`465` / `587` / `25`).
- `APP_MAIL_FROM_NAME` — `Onboarding Diary`; `APP_MAIL_HEALTH_CHECK_INTERVAL` — `PT15M`; `APP_CLEANUP_INTERVAL` — `PT15M`.
- `APP_MAIL_HOST` — empty (SMTP not configured). `APP_PUBLIC_BASE_URL`, `APP_MAIL_USERNAME`, `APP_MAIL_PASSWORD`, `APP_MAIL_FROM_ADDRESS` — empty; required when SMTP is configured. Email verification requires SMTP to be configured. `APP_MAIL_PASSWORD` is a secret: never logged, never returned by any API.
- Fixed values (not configurable in V2): 24 h expiry, 1 resend/min, 5 resends/day, 30 s SMTP timeouts (the cleanup and SMTP-check intervals are configurable).

### 16.7 Testing Focus (Extends Section 12.2)

Mock email service: **GreenMail** (`com.icegreen:greenmail-junit5`), an in-process SMTP server started per test class; no Docker or external account needed.
1. **Configuration:** Disabled by default; enabled without required SMTP/base-URL settings fails startup; port derivation per security mode; SSL/STARTTLS against GreenMail's SMTPS/STARTTLS listeners.
2. **Signup:** `EMAIL_VERIFICATION` role, email received by GreenMail with the correct sender name/address and a link built from `app.public-base-url`; disabled feature still creates `PENDING`.
3. **Verification:** Link with own session and correct password succeeds → `PENDING` and session revocation; another account's session, used, superseded, expired, and malformed tokens fail; wrong password returns `400` and the fifth invalidates the link; `MANDATORY` `PENDING` TOTP policy returns `ENROLLMENT_REQUIRED`.
4. **Restrictions:** Every non-allowed endpoint returns `403 EMAIL_NOT_VERIFIED`; Admin role assignment returns `409`; delete only for unverified accounts.
5. **Resend & expiry:** Previous link invalid after resend; 1/min and 5/day limits (clock injected via `java.time.Clock`); purge job deletes only expired unverified accounts; re-signup replacement.
6. **Failure paths:** GreenMail stopped → signup returns `503` with a readable message, no user row, and one committed `EMAIL_DELIVERY_FAILURE` notification.
7. **Health monitor:** Startup check, interval check, a notification only on change to failed, warning cleared on recovery, startup not blocked when unreachable.
8. **Notifications:** List/filter/pagination, acknowledge (who/when, excluded from counts, not deleted), acknowledge all, delete, `ADMIN`-only access.
9. **Frontend:** Verify page redirect/return, Account banner and resend cooldown, Notifications page, dashboard warning and count cards (MSW-backed).

### 16.8 Known Tradeoffs (V2)

- **Synchronous send:** Signup latency includes the SMTP round trip (bounded by 30 s timeouts); in exchange no account exists without a delivered message to the SMTP server.
- **Bounces are not tracked:** Only SMTP connection/send failures are detected; a later bounce leaves the account to expire after 24 hours.
- **Single-instance health state:** With several application instances, each would check and report independently; acceptable for the single-instance deployment.
- **Notifications are not pushed:** Admins see counts on page load / query refetch; no email or WebSocket alerts in V2.

---

## 17. V2 Architecture — Password Reset & Admin-Set Temporary Passwords

**Status:** Draft — under refinement for V2. Implements `doc/REQUIREMENTS.md` Sections 11.12 – 11.16 (US-49 – US-52).

### 17.1 Architecture Decisions (V2)

| ADR | Decision | Rationale & Tradeoffs |
|---|---|---|
| **ADR-20** | **Reset requests never reveal account existence** | `POST /api/auth/password-reset/request` always returns `202` with the same body, and sends nothing for unknown, ineligible, or rate-limited accounts. To keep timing similar, the email is sent after the response via `@TransactionalEventListener(AFTER_COMMIT)` + `@Async`; a send failure deletes the token and records an Admin notification. |
| **ADR-21** | **Forced password change is a login challenge, not a restricted session** | Reuses ADR-12: login returns a `PASSWORD_CHANGE` `mfa_challenges` row instead of a JWT, so no session exists with a temporary password and no route-level gate is needed. The step runs after `LOGIN_VERIFY` and before `FORCED_ENROLLMENT`. |
| **ADR-22** | **Temporary password state lives on `users`** | Two columns (`must_change_password`, `temp_password_expires_at`) keep login checks to the already-loaded user row; the temporary password itself is stored as the normal BCrypt `password_hash`. |

### 17.2 Components (Package-by-Layer)

| Layer | Component | Responsibility |
|---|---|---|
| `service/` | `PasswordResetService` | Request (eligibility, limits, token rotation, `PasswordResetRequestedEvent`), confirm (token, password rules, TOTP via `TwoFactorService`, session revocation, temporary-password clear, confirmation email after commit); expired rows are removed by `ExpiredDataPurgeJob` (Section 21.2). |
| `service/` | `PasswordResetMailer` | Reset-link and password-changed emails (plain text + HTML); failures record `EMAIL_DELIVERY_FAILURE` via `AdminNotificationService` and never propagate. |
| `service/` | `AuthService` (extended) | After a correct password: `must_change_password` with `temp_password_expires_at < now` → `401 TEMPORARY_PASSWORD_EXPIRED`; after the TOTP step (if any): `must_change_password` → `PASSWORD_CHANGE_REQUIRED` challenge; `login/password-change` sets the new password, clears flags, then continues to enrollment or issues the JWT. |
| `service/` | `AdminUserService` (extended) | `setTemporaryPassword(targetId, newPassword, adminVerification)`; generator uses `SecureRandom` (16 chars, V1 rules). |
| `controller/` | `AuthController` (extended), `AdminUserController` (extended) | HTTP binding for `doc/REQUIREMENTS.md` Section 11.15. |
| Frontend `features/auth/` | `ForgotPasswordPage` (`/forgot-password`), `ResetPasswordPage` (`/reset-password`), `ForcedPasswordChangeStep` (`/login/change-password`) | Public pages; challenge token kept in memory only; `ResetPasswordPage` calls `GET /api/auth/password-reset/{token}` and shows `VerificationCodeField` when `totp_required` is true. |
| Frontend `features/admin/` | `SetPasswordDialog` | Password field, **Generate**, copy-once display, Admin re-authentication field. |

### 17.3 Data Model (Liquibase `012-create-password-reset.yaml`)

```mermaid
erDiagram
    users ||--o| password_reset_tokens : "has (while a reset is pending)"

    users {
        boolean must_change_password "new, default false"
        timestamp temp_password_expires_at "new, nullable"
    }

    password_reset_tokens {
        uuid user_id PK "FK users.id, ON DELETE CASCADE"
        varchar token_hash "SHA-256 hex, unique, nullable (null = invalidated)"
        timestamp expires_at "issued + 30 min"
        timestamp last_sent_at
        int sends_today
        date sends_day "UTC day for sends_today"
        int failed_code_attempts "5 invalidates token"
        bigint version
    }
```

- Resend limits use the same pessimistic-lock pattern as Section 16.5; the row survives token use so daily limits persist until the purge job removes rows whose token is used or expired and whose `sends_day` is past.
- To tell the page whether to show the code field, `GET /api/auth/password-reset/{token}` (public) returns `{ valid, totp_required }` without consuming the token.

### 17.4 Login Sequence Extension

```mermaid
sequenceDiagram
    actor U as User
    participant FE as Frontend
    participant API as AuthService

    U->>FE: Email + temporary password
    FE->>API: POST /api/auth/login
    alt temp_password_expires_at < now
        API-->>FE: 401 TEMPORARY_PASSWORD_EXPIRED ("Contact an administrator for help.")
    else TOTP enrolled
        API-->>FE: TOTP_REQUIRED → POST /api/auth/login/verify
    end
    API-->>FE: PASSWORD_CHANGE_REQUIRED (challenge)
    U->>FE: New password ×2
    FE->>API: POST /api/auth/login/password-change
    API-->>FE: AUTHENTICATED (JWT) or ENROLLMENT_REQUIRED
```

### 17.5 Configuration & Fixed Values

- No new properties: availability follows `app.mail.host` (Section 16.6).
- Fixed values: reset link 30 min, 1 request/min, 5 requests/day, 5 wrong codes, temporary password 24 h, `PASSWORD_CHANGE` challenge 10 min.

### 17.6 Testing Focus (Extends Section 12.2)

1. **Availability:** SMTP not configured → link hidden and `404`; configured → GreenMail receives the reset email.
2. **Enumeration:** Identical status/body for known, unknown, disabled, unverified, and rate-limited emails.
3. **Reset:** 30-minute expiry, single use, superseded link, TOTP/recovery code required when enrolled, 5 wrong codes invalidate, sessions revoked, confirmation email; GreenMail stopped → notification and unchanged response.
4. **Admin set password:** Re-authentication, self/`EMAIL_VERIFICATION` rejection, session revocation, TOTP kept.
5. **Forced change:** `PASSWORD_CHANGE_REQUIRED` after TOTP and before enrollment; same-as-temporary rejected; expired temporary password returns `401` (clock injected).
6. **Frontend:** Forgot/reset pages, forced change step, Set password dialog with Generate (MSW-backed).

### 17.7 Known Tradeoffs (V2)

- **Async reset email:** A delivery failure is visible to Admins only (notification), never to the requester, by design.
- **Plain-text temporary password hand-off:** The Admin shares it out of band; the 24-hour expiry and forced change limit exposure.

---

## 18. V2 Architecture — Dashboard Pie Charts

Implements `doc/REQUIREMENTS.md` Section 11.18 (US-53). Frontend only; `GET /api/dashboard` is unchanged.

- **Library:** `@mui/x-charts` (`PieChart`, MIT community edition) — same MUI theme and styling system as the rest of the UI, so no second design system is introduced.
- **Component:** `features/dashboard/BreakdownPieChart` (`title`, ordered `{ key, label, count, color }[]`, `emptyText`) used by both breakdown cards; colors come from the MUI theme palette used by status chips (`Critical` `error.main` darkened 45%, `High` `error.main`, `Medium` `warning.main`, `Low` `grey[400]`; `Critical` is darkened so it stays distinguishable from `High`).
- **Legend:** Rendered by the component as an MUI list (`label — count`) rather than the chart's built-in legend, so zero-count categories still appear and the text is readable by screen readers; the SVG has `aria-hidden` plus a card-level `aria-label` summary.
- **Testing:** Vitest + Testing Library for legend counts (including zeros), category order, empty state, and filter-driven re-render; chart internals are not snapshot-tested.

---

## 19. V2 Architecture — Admin-Managed Departments & Task Categories

Implements `doc/REQUIREMENTS.md` Section 11.19 (US-54 – US-56). Uses the V1 `departments` / `task_categories` tables (`active`, nullable `task_categories.department_id`); no new tables.

### 19.1 Data Model Changes (Liquibase `014-reference-data-admin.yaml`)

- Add `version bigint` (optimistic locking, ADR-09) and `updated_at` to both tables.
- Category name uniqueness per scope `(department_id, lower(name))` is enforced in the service with a portable `lower(name)` lookup, because `NULL` `department_id` values never collide in unique indexes on H2/PostgreSQL/MariaDB. Existing `uk_departments_code`, `uk_departments_name`, and `uk_task_categories_code` constraints are kept.
- In-use checks reuse the existing `tasks(category_id)` and `users(department_id, role, account_status)` indexes.

### 19.2 Components

| Layer | Component | Responsibility |
|---|---|---|
| `service/` | `DepartmentAdminService`, `TaskCategoryAdminService` | CRUD, deactivate/reactivate, in-use checks (`EXISTS` queries on users, diary tables' `department_id`, `task_categories`, `tasks.category_id`), scope-lock check; `@CacheEvict(allEntries = true)` on `departments` / `taskCategories` caches after every mutation. |
| `service/` | `ReferenceDataService` (extended) | `selectableCategoriesFor(user)` = active global ∪ active categories of the user's department when that department is active; `include_inactive` lists for filters. |
| `service/` | `TaskService`, `AdminUserService` (extended) | Reject inactive/unavailable categories on create or category change (unchanged inactive category on update is allowed); reject inactive departments on user assignment. |
| `controller/` | `AdminDepartmentController`, `AdminTaskCategoryController` | HTTP binding for Section 11.19.6. |
| Frontend `features/admin/` | `DepartmentsPage`, `TaskCategoriesPage`, `DepartmentFormDialog`, `TaskCategoryFormDialog` | Tables, filters, dialogs; Delete disabled with a tooltip when the row's usage count is non-zero (server still enforces). |
| Frontend `components/` | `ReferenceOption` | Renders an *Inactive* chip next to inactive departments/categories in filters and on task details. |

### 19.3 Transactions & Concurrency

- Each mutation is one transaction with `@Version` checks. Delete runs the in-use `EXISTS` checks and the `DELETE` in the same transaction; a concurrent insert referencing the item fails on the FK constraint, which is mapped to `409 REFERENCE_DATA_IN_USE`.
- Deactivation does not touch referencing rows, so it never conflicts with diary edits.

### 19.4 Testing Focus

1. CRUD validation (code format/immutability, name uniqueness per scope, scope lock).
2. Delete vs. in-use for every reference type, including the FK race mapping.
3. Selectable-category matrix: global/department × active/inactive category × active/inactive department.
4. Task create/update with inactive category (new vs. unchanged), user assignment to inactive department.
5. Cache eviction after each mutation; filters with `include_inactive=true`.
6. Frontend pages, dialogs, disabled Delete tooltip, *Inactive* chips (MSW-backed).

---

## 20. V2 Architecture — Work Management & Collaboration

Implements `doc/REQUIREMENTS.md` Section 11.20 (US-57 – US-64).

### 20.1 Creator / Assignee Refactor

- `Task` no longer extends `OwnedDiaryEntry`'s `owner`: introduce `ScopedDiaryEntry` (`entryDate`, `department`, `manager`); `OwnedDiaryEntry extends ScopedDiaryEntry` adds `owner` (Issue, Feedback, AdditionalNote); `Task extends ScopedDiaryEntry` adds `creator` (`creator_id`, immutable) and `assignee` (`assignee_id`, immutable in V2).
- **Rename is intentional breakage:** the Java field, DTO fields, query parameters, `AccessScopeResolver` task predicate, React types, and CSV headers are renamed together; no `owner` alias is kept, so the compiler, TypeScript, and tests flag every missed task call site.
- `AccessScopeResolver.taskScope(user)`: `RECRUIT` → `assignee_id = me` (drafts: `creator_id = assignee_id = me`); `MANAGER`/`ADMIN` unchanged. Write checks move to a `TaskPermissionPolicy` (assignee: status/links/time/comments; creator Manager or current stamped Manager: detail fields/delete).

### 20.2 Data Model (Liquibase `013`–`017`)

| Changeset | Change |
|---|---|
| `015-task-creator-assignee` | Rename `tasks.owner_id` → `creator_id` (`renameColumn` with explicit `columnDataType` — required by MariaDB); rename `fk_tasks_owner` → `fk_tasks_creator` (drop/add); add `assignee_id` (backfill `= creator_id`, then `NOT NULL`, `fk_tasks_assignee`); replace `idx_tasks_owner_date` with `idx_tasks_assignee_date (assignee_id, entry_date)` and add `idx_tasks_assignee_status`; add `due_date date`, `estimate_hours decimal(6,2)`, index `idx_tasks_due_status (due_date, status)`. |
| `016-task-issue-links` | `task_issue_links(task_id, issue_id, created_at, created_by)`, PK `(task_id, issue_id)`, FKs with `ON DELETE CASCADE`; `BLOCKED` added to task status values. |
| `017-comments` | `comments(id, entity_type, entity_id, author_id, body varchar(2000), created_at, updated_at, deleted_at, version)`, index `(entity_type, entity_id, created_at)`. |
| `018-audit-events` | `audit_events(id, entity_type, entity_id, actor_id, occurred_at, field, old_value clob, new_value clob, draft boolean)`, index `(entity_type, entity_id, occurred_at)`; append-only (no update/delete in code). |
| `019-time-entries` | `time_entries(id, task_id, author_id, entry_date, minutes int, note varchar(500), version, created_at, updated_at)`. |

All changes use portable Liquibase types (H2 / PostgreSQL / MariaDB); the rename uses `renameColumn`.

### 20.3 Services & Invariants

- **`TaskBlockingService`:** single place that recomputes a task's blocked state after link/unlink, issue status change, task publish, or manual `BLOCKED` request — all in the triggering request's transaction, with optimistic locks on the affected tasks. Issue resolve therefore updates linked tasks atomically.
- **`TaskStatusMachine`** gains `BLOCKED`; only `TaskBlockingService` may leave `BLOCKED`.
- **`AuditRecorder`:** Hibernate-independent; services call `record(entity, actor, changes)` with a diff of DTO-level fields computed before save, inside the same transaction (no audit row without the change, and vice versa).
- **`CommentService`:** 15-minute edit window checked against `created_at` using the server clock; soft delete (`deleted_at`) so history and audit stay consistent.
- **Overdue** is computed in queries (`due_date < :today AND status <> 'COMPLETED'`) — never stored.
- **Board:** `GET /api/tasks/board` reuses the Task Log specification, grouped by status with a per-column page size cap (default 50, "load more").

### 20.4 Frontend

- `features/tasks/board/TaskBoardPage` with `@dnd-kit/core` (MIT, accessible keyboard drag); optimistic UI rolled back on `4xx`.
- Shared `CommentsPanel`, `HistoryTab`, `LinkedRecordsList`, `TimeEntriesPanel` components used by detail pages.

### 20.5 Testing Focus

1. Migration backfill (`assignee_id = creator_id`) on H2/PostgreSQL/MariaDB; grep/compile guard that no task code refers to `owner`.
2. Scope matrix for Manager-created vs. Recruit-created tasks across lists, details, dashboard, reports, CSV.
3. Blocking matrix: draft/published task × open/resolved/draft issue × link/unlink/resolve/publish, including concurrent issue resolve.
4. Comment permissions, edit window, closed-record rejection; Manager acknowledge.
5. Audit completeness and draft-history visibility.
6. Overdue boundary dates; time-entry totals; CSV columns.
7. Board drag rules, `Blocked` drop dialog, read-only Manager/Admin board.

---

## 21. V2 Cross-Cutting Architecture (Architecture Review)

Sections 15–20 were refined feature by feature. This section records the decisions that span them, closes gaps found in a review of the combined V2 design, and fixes the build order. Where it differs from an earlier V2 section, this section wins.

### 21.1 Architecture Decisions (V2, Cross-Cutting)

| ID | Decision | Rationale |
|---|---|---|
| **ADR-23** | **Bounded SMTP inside transactions (mail bulkhead + fast fail)** | ADR-17 keeps a DB connection open for up to 30 s per signup/resend send. To stop a slow SMTP server from exhausting the connection pool (default Hikari 10), synchronous sends go through `MailGateway.sendNow`, guarded by a `Semaphore` (3 permits, 2 s acquire wait → `503 EMAIL_DELIVERY_FAILED`). If `SmtpHealthMonitor` last saw `DOWN`, `sendNow` first runs an on-demand probe (at most once per minute) instead of a full 30 s send. |
| **ADR-24** | **One mail gateway, two delivery modes** | `MailGateway` owns templates, the `JavaMailSender`, failure → `AdminNotificationService.record` (`REQUIRES_NEW`), and secret-free error text. `sendNow` (in transaction; verification) and `sendAfterCommit` (`@TransactionalEventListener(AFTER_COMMIT)` + `@Async("mailExecutor")`; reset, password-changed). `mailExecutor`: 2 threads, queue 100, `AbortPolicy` — a full queue drops the send and records a notification, never blocking the request thread. |
| **ADR-25** | **Single application instance for V2** | In-process SMTP health (ADR-19), caches (ADR-10), `@Scheduled` jobs, and the mail executor all assume one instance — consistent with the H2 exercise setup. Running more than one instance needs ShedLock (DB-backed job locks) and shared SMTP status; deferred until a multi-instance deployment is required. |
| **ADR-26** | **Injected `Clock` and one business time zone** | All expiry, rate-limit, edit-window, and overdue logic reads time from a `java.time.Clock` bean (tests inject a fixed clock). Date-only rules (overdue, `sends_day`) use `app.business-time-zone` (default `UTC`), so "today" is the same for every user and every test. |
| **ADR-27** | **Polymorphic child tables are cleaned up by services, not FKs** | `comments` and `audit_events` use `(entity_type, entity_id)` without a FK (one table for four parents). Every delete of a diary record removes its links, time entries, comments, and audit events in the same transaction via `DiaryChildCleaner`; `task_issue_links` and `time_entries` also have real FKs with `ON DELETE CASCADE`. |

### 21.2 Background Jobs (Single Inventory)

| Job | Schedule | Work |
|---|---|---|
| `SmtpHealthMonitor.check` | Startup + `app.mail.health-check-interval` (`PT15M`) | `testConnection()`; notification on change to failed. |
| `ExpiredDataPurgeJob` | Startup + `app.cleanup.interval` (`PT15M`, `fixedDelayString`) | One job, one transaction per step: expired `EMAIL_VERIFICATION` users, expired/consumed `mfa_challenges`, `password_reset_tokens` whose token is used, cleared or expired and whose `sends_day` is past, expired TOTP setups (`pending_expires_at < now`: clear `pending_secret_encrypted`, and delete rows that were never confirmed). Replaces the separate per-feature jobs in Sections 15–17. |

Exactly two scheduled jobs exist in V2: one for all cleanup and one for the SMTP check. Each interval is an ISO-8601 duration validated at startup (minimum `PT1M`). All jobs are idempotent, log a single `INFO` summary line with counts, and never block startup.

### 21.3 Domain Rules Spanning Features

- **`BLOCKED` everywhere:** `TaskStatus` adds `BLOCKED`; the Task Log, board, dashboard, reports, and CSV gain a `Blocked` label and filter pill. Completion % stays `COMPLETED / published`, with `BLOCKED` counted as published.
- **Locking across aggregates:** Resolving an issue or publishing a task may change several tasks; `TaskBlockingService` loads affected tasks ordered by `id` with `PESSIMISTIC_WRITE` (deadlock-free ordering), and bumps their `version`. A Recruit editing one of those tasks at the same moment gets the normal `409 OPTIMISTIC_LOCK_CONFLICT` and reloads.
- **Deletes:** V1 rules stand (drafts only) plus the V2 Manager delete of an untouched `TODO` task (Section 11.20.2). Draft tasks may have links and time entries; ADR-27 removes them. Published records are never deleted, so comments and audit history are never orphaned.
- **Draft/private privacy in children:** Links (Manager view), comments, history, and time entries pass through the parent's `AccessScopeResolver` check first; `audit_events.draft = true` rows (changes while `DRAFT`/`PRIVATE`) are filtered for everyone except the creator.
- **Overdue:** `due_date < today(app.business-time-zone) AND status <> COMPLETED`; never stored, so no job updates it.
- **Reference data in diary rules:** Category selection (Section 19) is validated in `TaskService` for both Recruit- and Manager-created tasks, using the assignee's department.

### 21.4 Security Review Notes

- **Security filter chain (consolidated V2):** Public — signup, login, login challenge steps, password-reset request/lookup/confirm. Restricted tier (`EMAIL_VERIFICATION`, `PENDING`) — logout, `/api/account/**` (including `POST /api/account/verify-email`). Everything else as V1, plus `/api/admin/**` for Admin notifications, departments, categories.
- **Secrets inventory:** `APP_JWT_SECRET`, `APP_SECURITY_TOTP_ENCRYPTION_KEY`, `APP_MAIL_PASSWORD` — environment only, never logged, never in notifications or audit rows; startup fails if a required one is missing.
- **Account-takeover paths and their guards:** password reset (email + TOTP if enrolled, session revocation), Admin set password (Admin re-auth, 24 h expiry, forced change), Admin TOTP reset (Admin re-auth, session revocation), email verification (session + password + token). All four revoke sessions via `tokens_valid_after`.
- **Known gaps (accepted for V2):** No in-app login rate limit beyond TOTP attempt limits (V1 tradeoff stands) — mitigated at deployment by an edge proxy / WAF (e.g. Cloudflare) rate-limiting `/api/auth/**`; Admin security actions (role change, TOTP reset, set password, deletes) are logged at `INFO` with actor and target IDs but are not in `audit_events`, which covers diary records only.

### 21.5 Implementation Order & Dependencies

| Phase | Scope | Depends on | Why this order |
|---|---|---|---|
| 1 | `Clock` bean, `MailGateway`, `ExpiredDataPurgeJob`, Admin notifications (Sections 16, 21) | — | Shared by every email and expiry feature. |
| 2 | Allowed domains, TOTP (Section 15) | 1 | Introduces login challenges reused by 3. |
| 3 | Email verification, password reset, temporary passwords (Sections 16–17) | 1, 2 | Extends the challenge flow and mail gateway. |
| 4 | Admin departments & categories (Section 19) | — | Independent; needed before 5 so category rules apply to Manager-created tasks. |
| 5 | Creator/assignee refactor (Section 20.1) | — | Intentionally breaks all task code; land alone, fix every call site, full regression run. |
| 6 | Links/`BLOCKED`, Manager-assigned tasks, due dates & time, comments, audit, board (Section 20) | 4, 5 | Builds on the new task model. |
| 7 | Dashboard System row & pie charts (Sections 11.17–11.18, 18) | 1, 3, 6 | Shows counts produced by earlier phases. |

Each phase is one or more PRs into `rakhitha/main`, each with its own Liquibase changesets; changeset numbers are assigned in merge order, and a merged changeset is never edited.

### 21.6 Configuration Additions

- `APP_BUSINESS_TIME_ZONE` — `UTC` (ADR-26).
- Fixed (not configurable in V2): mail bulkhead 3 permits / 2 s wait, `mailExecutor` 2 threads / queue 100, on-demand SMTP probe at most once per minute.

---

## 22. V2 Architecture — UX Review Impacts

The approved V2 mockups (`doc/ux-v2-prototype.html`) add two backend-visible changes — linking from the issue side and the Admin User Account Detail page — and confirm the rest are frontend-only. Implements `doc/REQUIREMENTS.md` Sections 11.20.3 and 11.21.

### 22.1 Architecture Decisions

| ID | Decision | Rationale |
|---|---|---|
| **ADR-28** | **One link service behind task-side and issue-side endpoints** | `POST/DELETE /api/issues/{id}/links` and `/api/tasks/{id}/links` both call `TaskIssueLinkService.link/unlink(taskId, issueId, actor)`. Validation (same Recruit, draft-issue rule, `LINK_TARGET_CLOSED`), the `task_issue_links` row, `TaskBlockingService` recompute, and audit events on both records are identical, so the result never depends on which page the user started from. |
| **ADR-29** | **Fixed lock order: issue before tasks** | The `version` sent by the client is the record on the user's page (optimistic check). The service then takes `PESSIMISTIC_WRITE` locks in one order for every link, unlink, resolve, and publish path — the issue first, then tasks by `id` (extends Section 21.3) — so a task-side link and an issue-side link or resolve racing on the same pair cannot deadlock. |
| **ADR-30** | **Account-detail facts are columns, written without `@Version`** | `last_login_at` is updated with a JPQL bulk update when a session is issued, so a sign-in never causes `409 OPTIMISTIC_LOCK_CONFLICT` for an Admin editing the same user. `password_changed_at` and `email_verified_at` change only inside transactions that already update the user. |
| **ADR-31** | **No active-session count** | JWTs are stateless (ADR-05), so the number of live sessions is unknown. The page shows the last revocation time (`tokens_valid_after`) instead; a session table is not added for V2. |

### 22.2 Data Model (Liquibase `013-user-account-detail.yaml`)

| Column on `users` | Type | Set by | Backfill |
|---|---|---|---|
| `last_login_at` | `timestamp`, nullable | Session issuance (login, login challenge completion, signup, verification) | `NULL` ("Never" in the UI) |
| `password_changed_at` | `timestamp`, not null | Change password, reset, forced change, Admin set password | `created_at` |
| `email_verified_at` | `timestamp`, nullable | `POST /api/account/verify-email` | `NULL` (accounts created before or without verification) |

No change to `task_issue_links`. Portable types only (ADR-03).

### 22.3 Components

| Layer | Component | Change |
|---|---|---|
| `service/` | `TaskIssueLinkService` (new, extracted from `TaskService`) | `link`, `unlink`, `createTaskAndLink(issueId, newTask)` and `createIssueAndLink(taskId, newIssue)`; the create variants reuse `TaskService.create` / `IssueService.create` validation (category rules, Section 21.3) in the same transaction. |
| `controller/` | `IssueLinkController` (new) | Issue-side endpoints; returns the issue DTO with its linked tasks. |
| `service/` | `AdminUserQueryService` (new, read-only) | Builds `AdminUserDetailDto` in one transaction from `users`, `user_totp`, a recovery-code count, `TotpPolicyResolver`, and the verification token; no secrets, hashes, or codes leave the service. The list query adds `totp_enrolled` via a `LEFT JOIN` on `user_totp` (`enrolled_at IS NOT NULL`) — no per-row queries. |
| `controller/` | `AdminUserController` (extended) | `GET /api/admin/users/{id}`; existing action endpoints unchanged. |
| Frontend `features/admin/users/` | `ManageUsersPage` (list only), `UserAccountDetailPage` (`/admin/users/:id`) | All user dialogs (edit, disable/handover, set password, reset 2FA, resend, delete) move to the detail page; each action invalidates the `['admin-user', id]` and list queries. |
| Frontend `features/account/` | `EnrollTotpDialog` (extended) | Three steps (scan, confirm, recovery codes); shows the 10-minute expiry from `expires_at` in the `enrollment/start` response; **Download .txt** builds the file in the browser — codes are never fetched again. |
| Frontend `components/` | `LinkRecordDialog`, `LinkedRecordsList` | One dialog in two modes (task → issue, issue → task), each with *existing* and *new* tabs; candidate lists use the existing `GET /api/issues` / `GET /api/tasks` filters (published open issues; tasks not `COMPLETED`, drafts included). |

### 22.4 Security Notes

- `enrollment/start`, recovery-code, and temporary-password responses send `Cache-Control: no-store`; the `otpauth://` URI and setup key are kept in component state only, never in React Query caches, `localStorage`, or logs.
- `GET /api/admin/users/{id}` is `ADMIN` only and returns counts and timestamps, never `secret_encrypted`, code hashes, or token hashes.

### 22.5 Frontend-Only Changes (No Architecture Impact)

- Overdue: board cards show an **Overdue** badge; lists and detail pages show the due date in red (`overdue` is already in the task DTO, Section 11.20.9).
- Board columns keep a minimum width and the board scrolls horizontally on narrow screens.
- Dashboard pie charts keep the implemented `BreakdownPieChart` styling (theme colors: Critical dark red, High red, Medium warning, Low grey; square legend swatches with counts and a total).

### 22.6 Implementation Order

- `013-user-account-detail` and the User Account Detail page land in **phase 3** (Section 21.5), since the Security section shows TOTP and temporary-password state.
- Issue-side linking lands in **phase 6** with task-side linking; `TaskIssueLinkService` is built once and used by both controllers.

### 22.7 Testing Focus

1. Link parity: the same link made from either side yields identical rows, task status, and audit events; `LINK_TARGET_CLOSED` from both sides.
2. Concurrent task-side link + issue resolve on the same pair: no deadlock, consistent final status.
3. `createTaskAndLink` rolls back the task when the link fails.
4. A login during an Admin edit does not raise `409 OPTIMISTIC_LOCK_CONFLICT`.
5. Detail DTO contains no secret or hash fields (JSON snapshot test); `no-store` headers present.

---

## 23. V3 Architecture — Checklists, Search & Tags, Analytics, Management Reports

Implements `doc/REQUIREMENTS.md` Section 12 (US-67 – US-82) and the V3 UX (`doc/UX.md` Section 6). V1/V2 rules stand unless stated: package-by-layer, one `@Transactional` service call per request (ADR-08), `@Version` + client `version` on mutations (ADR-09), scoping only through `AccessScopeResolver`, portable Liquibase YAML (ADR-03), injected `Clock` + `app.business-time-zone` (ADR-26), single instance (ADR-25). No new scheduled job is added; the V2 inventory (Section 21.2) stays at two jobs.

### 23.1 Architecture Decisions (V3)

| ID | Decision | Rationale |
|---|---|---|
| **ADR-32** | **Checklist generation runs inside the triggering transaction; a unique `(checklist_id, recruit_id)` constraint is the duplicate guard** | One `ChecklistGenerationService.generate(checklist, recruit, mode, actor)` serves AUTO (called from `AdminUserService` assignment) and MANUAL. All tasks + the run commit or roll back together, so an AUTO failure rolls back the assignment as required. The constraint (not a pre-check) closes the concurrent-request race; the run row is flushed **before** tasks so a clash fails fast and maps to `409 CHECKLIST_ALREADY_RUN`. |
| **ADR-33** | **Lock order `users` row → checklists by `id`** | AUTO already holds the recruit's row (Admin update). MANUAL takes `PESSIMISTIC_WRITE` on the recruit first, then the checklist. Same order on both paths, so the FK share-lock that the run insert takes on `users` cannot deadlock against an Admin assignment. Checklist edits/disable take the checklist row lock via `@Version` update, so generation never reads a half-edited template. |
| **ADR-34** | **Per-entity tag tables (`task_tags`, `issue_tags`) mirroring `note_tags`** | Keeps real FKs with `ON DELETE CASCADE` (no ADR-27 polymorphic cleanup), the same composite PK + `(tag)` index, and one shared `TagNormalizer` (trim, lowercase, ≤30, ≤20, dedupe) extracted from the Note code. Tag cloud = three scoped `GROUP BY tag` queries merged in memory (top 30). |
| **ADR-35** | **Search = portable `LOWER(col) LIKE :pattern ESCAPE '\'` over the existing scoped Specifications; no full-text engine** | Works unchanged on H2 / PostgreSQL / MariaDB and reuses the list pages' scope and privacy predicates, so search can never show more than the lists. Contains-matching cannot use B-tree indexes; it scans only rows already narrowed by scope (recruit / manager / department), which is acceptable at onboarding-diary volumes. `SearchService` hides the query behind one interface so a trigram/external index can replace it later. |
| **ADR-36** | **PDF via browser print (amends ADR-07)** | The Recruit Progress Summary page is printed with a print stylesheet; no server PDF library, no second layout, no `format=PDF` API. Differences between browsers are accepted (Section 12.4). |
| **ADR-37** | **Stored event timestamps, bucketed in Java** | `tasks.completed_at`, `issues.published_at`, `issues.resolved_at` are set by the state machines in the same transaction as the status change. Trend endpoints load only the timestamp column for the scoped range and bucket it in Java with `ZoneId` = business zone (Day / ISO week, Monday start / calendar month). This avoids dialect-specific `date_trunc` / `DATE_FORMAT` SQL. Range limits (92 days / 104 weeks / 60 months) bound the work. |
| **ADR-38** | **Report figures from one `ProgressAggregator`, shared by dashboard, preview and CSV** | Scoped `COUNT` / `SUM` / `GROUP BY` queries (no entity lists in memory), so the Progress Summary page, its CSV, the Team Rollup and dashboard cards always show the same numbers. CSV writers stay presentation-layer (Section 10.2). |
| **ADR-39** | **`users.recruit_since` is system-set and separate from the user-editable `start_date`** | `start_date` (V1) is self-declared and editable; cohorts need a value users cannot change. `recruit_since` is set once, when an Admin first gives the user the `RECRUIT` role, and never changed by profile edits. |

### 23.2 Data Model (Liquibase `020`–`024`)

| Changeset | Change |
|---|---|
| `020-checklists` | `checklists(id, department_id FK, name varchar(100), name_key varchar(100), description varchar(1000), creation_mode varchar(10) AUTO/MANUAL, enabled boolean, created_by FK users, version, created_at, updated_at)`, unique `(department_id, name_key)` (`name_key` = lowercased name, same pattern as Section 19). `checklist_items(id, checklist_id FK ON DELETE CASCADE, sort_order int, title varchar(150), description varchar(4000), category_id FK NULL, priority, due_in_days int NULL CHECK ≥0, estimate_hours decimal(6,2) NULL)`, index `(checklist_id, sort_order)`. Items are replaced as a set on `PUT` (the checklist's `version` guards the whole document). |
| `021-checklist-runs` | `checklist_runs(id, checklist_id FK, recruit_id FK users, mode, generated_by FK users NULL = System, generated_at)`, **unique `(checklist_id, recruit_id)`**, index `(recruit_id)`. `tasks.checklist_run_id` FK NULL + index `(checklist_run_id, status)`. Runs are never deleted; checklist delete is allowed only with no runs (FK would also block it). |
| `022-task-issue-tags` | `task_tags(task_id, tag varchar(30))`, `issue_tags(issue_id, tag varchar(30))`: composite PK, index `(tag)`, FK `ON DELETE CASCADE`. |
| `023-event-timestamps` | Add `tasks.completed_at`, `issues.published_at`, `issues.resolved_at` (timestamp, NULL) + indexes `(manager_id, completed_at)`, `(manager_id, published_at)`, `(manager_id, resolved_at)`. Backfill with portable `update … valueComputed` sub-selects on `audit_events` (`field = 'Status'`): `completed_at` = latest row with `new_value = 'Completed'`; `published_at` = earliest row with `old_value = 'Draft'`; `resolved_at` = latest `new_value = 'Resolved'` for issues currently resolved. Records with no matching history stay `NULL` (excluded from trends only). |
| `024-recruit-since` | `users.recruit_since date NULL`; backfill for current `RECRUIT` users = `start_date` if set, else `CAST(created_at AS DATE)` — there is no role-change history to read (Admin actions are only logged, Section 21.4). |

All types are portable; the backfill sub-selects reference only `audit_events`, so MariaDB's "can't update a table used in the sub-query" rule does not apply. Each changeset is tested on H2, PostgreSQL and MariaDB.

### 23.3 Components (Package-by-Layer)

| Layer | New / changed |
|---|---|
| `controller` | `ChecklistController` (`/api/checklists/**`, runs, duplicate), `RecruitChecklistController` (`/api/recruits/{id}/checklist-progress`), `SearchController` (`/api/search`), `TagController` (`/api/tags/suggest`), `DashboardController` (+ `/tags`, `/trends`, `/categories`, `/overdue-buckets`), `ReportController` (+ `recruit-progress/{id}`, `team-rollup`, `open-risks`, `feedback-themes`, new export types). |
| `service` | `ChecklistService` (CRUD, enable validation, duplicate), `ChecklistPermissionPolicy` (Admin: all; Manager: own department; Recruit: none), `ChecklistGenerationService` (ADR-32/33), `ChecklistProgressService`; `TagNormalizer`, `TagService` (replace-set on save, suggestions, cloud); `SearchService`; `DashboardAnalyticsService` + `PeriodBucketer` (pure, `Clock`-driven); `ProgressAggregator`, `ReportService` (+ four report builders). `TaskStatusMachine` / `IssueStatusMachine` set and clear the event timestamps. `AdminUserService.updateUser` / `enableUser` call `ChecklistGenerationService.runAutoChecklists(recruit)` and set `recruit_since`. |
| `repository` | `ChecklistRepository`, `ChecklistItemRepository`, `ChecklistRunRepository`, `TaskTagRepository`, `IssueTagRepository`; aggregate/projection queries on `TaskRepository` / `IssueRepository` / `FeedbackRepository`. |
| `export` | `RecruitProgressCsvExporter`, `TeamRollupCsvExporter`, `OpenRisksCsvExporter`, `FeedbackThemesCsvExporter` (same formula-injection guard); Task / Issue CSVs gain `Tags`, Task CSV gains `Checklist`. |
| `frontend` | `features/checklists` (list, detail/editor, Duplicate and Generate dialogs, runs tab), `features/search` (`/search`), dashboard `ChecklistProgressCards`, `TagCloudCard`, `TrendCharts`, `CategoryBreakdownPage` (`/dashboard/categories`), shared `TagEditor` / `TagFilter` (Any/All), `features/reports/progress` (`/reports/progress/:recruitId`) + `PrintLayout`. Charts use the existing `@mui/x-charts`. |

### 23.4 Checklists — Transactions & Rules

- **AUTO trigger:** inside `AdminUserService` after the user is saved, if the user is `RECRUIT`, active, and the change gives them a department **and** a Manager where before they lacked either, run every **enabled AUTO** checklist of that department not yet run for them, in `id` order. A Manager-only change does not trigger (before already had both). Enabling an AUTO checklist never backfills.
- **MANUAL:** `POST /api/checklists/{id}/runs {recruit_id, version}` — Manager: recruit must be theirs and in the checklist's department; Admin: any active Recruit in it. Checklist must be enabled and `MANUAL`.
- **Generation validation:** every row must still be valid (title present, category active and Global or in the department). If not, `409 CHECKLIST_INVALID` with the row numbers; for AUTO this rolls back the Admin's assignment (approved behavior), so the error message names the checklist to fix or disable. To keep this rare, `TaskCategoryAdminService` **blocks deactivating (and deleting) a category used by a row of an enabled checklist** with `409 REFERENCE_DATA_IN_USE` (decision: block, not fail later); a disabled checklist does not block it.
- **Generated task:** built through the same `TaskService` factory as Manager-assigned tasks (US-58), so stamping, permissions, audit (`CREATED` event with *"Generated from checklist …"*) and category rules are not duplicated. `due_date = today(business zone) + due_in_days`.
- **Duplicate:** one transaction creates the checklist (disabled, `name` + *(copy)* on clash), copies rows, maps categories (Global kept; department category → active same-name category in target; else create when `create_missing_categories`, code `<source>_<target dept code>`, else `NULL`). A code clash is `409 DUPLICATE_CODE` and nothing is saved.
- **Progress:** one grouped query per run set: `COUNT(*)`, `COUNT(status = COMPLETED)`, `SUM(estimate_hours)`, `SUM(estimate_hours) FILTER completed` (as `CASE`), overdue count (Section 21.3 predicate), plus `SUM(time_entries.minutes)` for logged hours. Draft tasks cannot exist in runs (generated tasks start in `TODO`).

### 23.5 Tags & Search

- **Tags** are saved as a replace-set with the parent (`DELETE` + `INSERT` in the same transaction); tag changes add one audit row (`Tags`, old/new joined). Edit rights reuse `TaskPermissionPolicy` detail-edit (creator) and Issue owner rules.
- **Multi-tag filter:** `ANY` = `EXISTS (… tag IN :tags)`; `ALL` = `(SELECT COUNT(DISTINCT tag) … tag IN :tags) = :n`. Both are plain JPQL sub-queries, added to the existing list Specifications.
- **Search:** `q` is trimmed, `< 2` characters → `400 SEARCH_QUERY_TOO_SHORT`; split on whitespace (max 5 words), each word escaped (`\`, `%`, `_`) and every word must match one of the type's fields or tags. Per request: four `COUNT` queries (type counts) + one page query for the selected type (or top 5 per type for *All*). Fields: Task title/description/tags; Issue title/description/resolution notes/tags; Feedback subject/details; Note title/content/tags. Comments are not searched.
- **Scope:** each type reuses its list Specification from `AccessScopeResolver` — Recruit: own records incl. drafts/private; Manager: published/shared stamped to them; Admin: all published/shared.
- **Suggestions:** `GET /api/tags/suggest?prefix=` — distinct tags (prefix match, limit 10) on records the caller can edit.

### 23.6 Dashboard Analytics

- **Dashboard summary** (`/api/dashboard`): returns KPIs plus `tasks.byPriority`, `tasks.blockedByPriority`, and `issues.openBySeverity` breakdowns for the three Dashboard pie charts.
- **Trends** (`/api/dashboard/trends`): resolve the range from the time-series date filter (`date_from` / `date_to`, or `range=LAST_12_MONTHS|ALL_TIME`; default rolling last 12 months), validate the limits (`400 TREND_RANGE_TOO_LARGE`), query scoped timestamps in `[start, end)` (`Task.createdAt` & `Task.completedAt` for the dual-series **Task Trend**, `Issue.publishedAt` & `Issue.resolvedAt` for **Issue Trend**), bucket with `PeriodBucketer` (empty buckets = 0, `partial` flag on the first/last bucket). Average days to resolve = mean of `resolved_at − published_at` for issues resolved in range. The date filter applies only to `/api/dashboard/trends` (not counters, pie charts, tag cloud, categories, or overdue buckets).
- **Categories:** `GROUP BY category, status` over published tasks; `limit=10` folds the rest into *Other*.
- **Overdue buckets:** load `due_date` for overdue tasks (Section 21.3 predicate, same Specification as the Overdue counter) and bucket days overdue into 1…14, 15–30, 31+ in Java; a test asserts the sum equals the counter.
- Responses are not cached (ADR-10: no stale counts after a change).

### 23.7 Management Reports

- `ProgressAggregator.forRecruit(recruitId, range)` returns tiles, category/priority breakdowns, open issues by severity, issues by status, resolved issues by resolution-time buckets (`UNDER_1_DAY`, `DAYS_1_3`, `DAYS_4_7`, `DAYS_8_PLUS` using `< 1.0`, `< 4.0`, `< 8.0`, `>= 8.0` days), average days to resolve, feedback by type, and checklist progress; used by `/api/reports/recruit-progress/{id}` (page, with the last four pies in a 2×2 grid) and `type=RECRUIT_PROGRESS` CSV (sectioned: one block per figure group, `section` column first).
- **Team Rollup:** one grouped query per figure, keyed by recruit, merged in memory (no N+1). Last activity = max of the recruit's record `updated_at`, comment and time-entry timestamps visible in scope.
- **Open Risks:** open (`OPEN`/`IN_PROGRESS`) issues with severity `HIGH`/`CRITICAL` **or** an existing link to a non-completed task; sort `severity DESC, published_at ASC`.
- **Feedback Themes:** `GROUP BY` cohort month (from `recruit_since`, bucketed in Java), department, type, open/closed.
- **Scope:** Manager → recruits currently assigned; Admin → all, with `department_id` / `manager_id` filters; Recruit → own Progress Summary only (`403` for other types or recruits). Drafts and private notes are excluded by the shared Specifications.

### 23.8 Security & Authorization

- Checklist endpoints: `ChecklistPermissionPolicy` checks department ownership on every read and write (Manager of another department gets `404` on single-record ID reads/writes, matching existing record-hiding behavior, and `403 CHECKLIST_OUT_OF_SCOPE` when creating or filtering another department); Recruits get `403` on `/api/checklists/**`.
- Run progress: Recruit — own runs only; Manager — runs of their recruits; Admin — any.
- Search / tag cloud / suggestions / reports only use `AccessScopeResolver` Specifications; no new scoping code path. Search input is bound as a parameter (never concatenated); `LIKE` wildcards are escaped.
- No new secrets, no new public endpoints, no new configuration.

### 23.9 Print Layout (Export PDF)

- **Export PDF** calls `window.print()`. `PrintLayout` wraps the report in a `<table>` whose `<thead>` holds the report header, so browsers repeat it on each printed page.
- `@media print`: hide `AppBar`, nav `Drawer`, filters, buttons, banners and snackbars (MUI `displayPrint="none"` / a `no-print` class); remove page padding; cards use `break-inside: avoid`; charts render with `skipAnimation` so the printed SVG is complete.
- `@page { size: A4 portrait; margin: 12mm }`; Letter falls back to the browser's page size.

### 23.10 Implementation Order & Dependencies

| Phase | Scope | Depends on | Why this order |
|---|---|---|---|
| 8 | Event timestamps + backfill, `recruit_since` (`023`, `024`); state-machine updates | — | Charts and reports read them; backfill must run before new data accumulates. |
| 9 | Tags on tasks/issues, multi-tag filters, suggestions (`022`) | — | Search and tag cloud depend on the tag tables. |
| 10 | Global search + dashboard search bar + tag cloud | 9 | Reuses tag sub-queries. |
| 11 | Checklists: CRUD, duplicate, AUTO/MANUAL generation, progress, filters (`020`, `021`) | — | Independent of 8–10; largest feature. |
| 12 | Dashboard analytics charts + category page | 8 | Needs timestamps. |
| 13 | Management reports, Progress Summary page, print layout | 8, 11 | Reports include checklist progress and cohorts. |

Phases 9–10 and 11 can run in parallel with 8 and 12. Changeset numbers are assigned in merge order (Section 21.5 rule).

### 23.11 Testing Focus (Extends Section 12.2)

1. **Migrations** `020`–`024` on H2 / PostgreSQL / MariaDB, including the audit-based backfill (tasks completed before V2 history stay `NULL`).
2. **Checklist generation:** AUTO trigger matrix (first department+Manager, Manager-only change, disabled/MANUAL checklist, already run), rollback of the assignment on `CHECKLIST_INVALID`, concurrent MANUAL runs → one `409`, concurrent Admin assignment + MANUAL run (no deadlock), due-date boundary in a non-UTC business zone, creator = Manager at generation time.
3. **Checklist permissions:** Manager of another department, Recruit, Admin; delete with runs blocked; edits do not change existing tasks; duplicate category mapping and code clash.
4. **Tags:** normalization, replace-set, creator-only editing on Manager tasks, `ANY`/`ALL` on all four lists and the board, CSV columns.
5. **Search:** role × type × draft/private matrix equals the list pages; wildcard escaping (`%`, `_`, `\`); multi-word AND; min length; CLOB fields on all three databases.
6. **Analytics:** `PeriodBucketer` unit tests (DST change, ISO week across a year end, partial periods, empty buckets, limits); overdue buckets sum = Overdue counter; category top 10 + Other.
7. **Reports:** figures identical across page, CSV and dashboard cards; scope per role; Open Risks inclusion rule and sort; cohort grouping by `recruit_since`.
8. **Print & E2E (Playwright suite):** permanent Playwright suite in the repo covers V3 E2E per role, `page.pdf()` / print-media layout (no app bar, nav or buttons; repeated header on page 2), and User Guide screenshot capture.
