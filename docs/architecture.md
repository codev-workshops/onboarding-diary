# Architecture

How the bootstrapped stack (see [decisions.md](./decisions.md)) grows into the MVP. Endpoints:
[api-spec.md](./api-spec.md); tables: [database-schema.md](./database-schema.md); defaults `G<n>`:
[requirements-gaps.md](./requirements-gaps.md).

## System context

```mermaid
flowchart LR
    recruit(["Recruit<br/>logs tasks, issues, notes, feedback"])
    manager(["Manager<br/>follows own recruits, gives feedback, reports"])
    admin(["Admin<br/>manages users and roles"])
    diary["Onboarding Diary<br/>web application"]
    mail["Reset-link delivery<br/>(ResetTokenSender; dev: log output)"]

    recruit -->|HTTPS, browser| diary
    manager -->|HTTPS, browser| diary
    admin -->|HTTPS, browser| diary
    diary -->|password reset link| mail
```

## Containers

```mermaid
flowchart LR
    user(["Browser<br/>Recruit / Manager / Admin"])

    subgraph app["Onboarding Diary"]
        fe["Frontend<br/>Next.js 16 App Router, React 19, TypeScript<br/>TanStack Query, RHF + Zod, Tailwind<br/>:3000"]
        be["Backend API<br/>Spring Boot 4.1, Java 21<br/>Spring Security (JWT resource server), JPA<br/>:8080"]
        db[("Database<br/>H2 in-memory (dev/test)<br/>schema by Flyway")]
    end

    user -->|"pages + /api/* (same origin)"| fe
    fe -->|"rewrite /api/* → BACKEND_URL/api/*<br/>JSON, Authorization: Bearer"| be
    be -->|JDBC| db
    msw["MSW mocks<br/>(Vitest; browser opt-in)"] -.->|replaces backend| fe
```

Backend packages already scaffolded in `com.codev.diary`: `users`, `tasks`, `issues`, `feedback`, `notes`,
`dashboard`, `reports` (+ `security`, `config`, `health`). Each feature package holds controller → service →
repository plus DTO records; controllers carry `@PreAuthorize(RoleExpressions.*)`, services apply row scoping (G17).
The frontend calls the API only through the typed `openapi-fetch` client generated from `openapi.yaml`.

## ER diagram

```mermaid
erDiagram
    users ||--o{ users : "manages (manager_id)"
    users ||--o{ password_reset_tokens : has
    users ||--o{ refresh_tokens : has
    users ||--o{ tasks : "owns (recruit_id)"
    users ||--o{ tasks : "creates (created_by)"
    users ||--o{ issues : "reports (reporter_id)"
    users |o--o{ issues : "assigned (assignee_id)"
    tasks |o--o{ issues : "relates to (task_id)"
    issues ||--o{ issue_comments : has
    users ||--o{ issue_comments : writes
    users ||--o{ feedback : "gives (author_id)"
    users ||--o{ feedback : "receives (recipient_id)"
    users ||--o{ notes : writes

    users {
        BIGINT id PK
        VARCHAR email UK
        VARCHAR password_hash
        VARCHAR full_name
        VARCHAR role "ADMIN|MANAGER|RECRUIT"
        BIGINT manager_id FK
        DATE start_date
        BOOLEAN active
        BOOLEAN must_change_password
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    password_reset_tokens {
        BIGINT id PK
        BIGINT user_id FK
        CHAR token_hash UK
        TIMESTAMP expires_at
        TIMESTAMP used_at
        TIMESTAMP created_at
    }
    refresh_tokens {
        BIGINT id PK
        BIGINT user_id FK
        CHAR token_hash UK
        TIMESTAMP expires_at
        TIMESTAMP revoked_at
        TIMESTAMP created_at
    }
    tasks {
        BIGINT id PK
        BIGINT recruit_id FK
        BIGINT created_by FK
        VARCHAR title
        VARCHAR description
        VARCHAR category
        VARCHAR status "TODO|IN_PROGRESS|BLOCKED|DONE"
        DATE due_date
        TIMESTAMP completed_at
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    issues {
        BIGINT id PK
        BIGINT reporter_id FK
        BIGINT assignee_id FK
        BIGINT task_id FK
        VARCHAR title
        VARCHAR description
        VARCHAR priority "LOW|MEDIUM|HIGH"
        VARCHAR status "OPEN|IN_PROGRESS|RESOLVED|CLOSED"
        TIMESTAMP resolved_at
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    issue_comments {
        BIGINT id PK
        BIGINT issue_id FK
        BIGINT author_id FK
        VARCHAR body
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    feedback {
        BIGINT id PK
        BIGINT author_id FK
        BIGINT recipient_id FK
        VARCHAR direction "MANAGER_TO_RECRUIT|RECRUIT_TO_MANAGER"
        SMALLINT rating
        VARCHAR body
        TIMESTAMP created_at
    }
    notes {
        BIGINT id PK
        BIGINT author_id FK
        DATE entry_date
        VARCHAR title
        CLOB body
        BOOLEAN is_private
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
```

## Auth sequence

Login, an authenticated call, and expiry (G12). Password reset follows G10.

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant FE as Next.js frontend
    participant BE as Spring Boot API
    participant SEC as Security filter chain
    participant DB as H2

    U->>FE: Submit email + password on /login
    FE->>BE: POST /api/v1/auth/login {email, password}
    BE->>DB: SELECT user by email
    DB-->>BE: user (password_hash, role, active)
    alt unknown, inactive or wrong password
        BE-->>FE: 401 problem+json "Invalid email or password"
        FE-->>U: Show error
    else valid
        BE->>BE: BCrypt match, sign JWT (sub=userId, role, exp=60 min)
        BE->>DB: INSERT refresh_tokens (SHA-256 hash)
        BE-->>FE: 200 {accessToken, refreshToken, expiresIn, user}
        FE->>FE: Keep token in memory/sessionStorage
        alt user.mustChangePassword
            FE-->>U: Redirect to change-password
        else
            FE-->>U: Redirect to dashboard
        end
    end

    U->>FE: Open a protected page
    FE->>BE: GET /api/v1/... Authorization: Bearer JWT
    BE->>SEC: Validate signature + exp, load ROLE_x
    SEC->>DB: Check users.active
    alt token invalid/expired or user inactive
        SEC-->>FE: 401 problem+json
        FE->>BE: POST /api/v1/auth/refresh {refreshToken} (once)
        alt refresh ok
            BE-->>FE: 200 new tokens (old refresh token revoked)
            FE->>BE: Retry original request
        else refresh rejected
            BE-->>FE: 401 problem+json
            FE-->>U: Clear tokens, redirect /login?expired=1
        end
    else role not allowed by @PreAuthorize
        SEC-->>FE: 403 problem+json
    else allowed
        SEC->>BE: Controller → service (row scope)
        BE-->>FE: 200 JSON
    end
```

## Task-completion request flow

A recruit marks a task done (US-TASK-04, G5).

```mermaid
sequenceDiagram
    autonumber
    actor R as Recruit
    participant UI as TaskList (TanStack Query)
    participant API as openapi-fetch client
    participant C as TaskController
    participant S as TaskService
    participant Repo as TaskRepository
    participant DB as H2

    R->>UI: Click "Mark done" on task 42
    UI->>UI: Optimistic update (status DONE)
    UI->>API: PATCH /api/v1/tasks/42/status {status: DONE}
    API->>C: Bearer JWT (ROLE_RECRUIT)
    C->>C: @PreAuthorize(ANY_ROLE), validate body
    C->>S: changeStatus(42, DONE, caller)
    S->>Repo: findById(42)
    Repo->>DB: SELECT tasks WHERE id = 42
    DB-->>Repo: row
    alt not found or out of scope (recruit_id ≠ caller)
        S-->>C: NotFound
        C-->>UI: 404 problem+json
        UI->>UI: Roll back, show toast
    else transition not allowed (e.g. already DONE)
        S-->>C: InvalidTransition
        C-->>UI: 409 problem+json
        UI->>UI: Roll back, show message
    else allowed
        S->>S: status = DONE, completed_at = now(), updated_at = now()
        S->>Repo: save(task)
        Repo->>DB: UPDATE tasks ...
        S-->>C: TaskDto
        C-->>UI: 200 TaskDto
        UI->>UI: Invalidate ["tasks"] and ["dashboard"] queries
        UI-->>R: Task shows Done, progress updated
    end
```

## Cross-cutting

| Concern | Approach |
| ------- | -------- |
| Errors | `ProblemDetail` (`application/problem+json`) everywhere, incl. 401/403 from `ProblemDetailSecurityHandler`; validation errors list fields. |
| Validation | Bean Validation on request records; Zod schemas mirror them in forms. |
| Contract | `openapi.yaml` first → generated TS types; `OpenApiContractTest` blocks drift. |
| Config | Env vars with safe defaults (`.env.example`); new: `JWT_SECRET`, `JWT_TTL_MINUTES`, `REFRESH_TOKEN_TTL_DAYS`, `RESET_TOKEN_TTL_MINUTES`. |
| Observability | `/actuator/health`; structured request logs without passwords or raw tokens. |
