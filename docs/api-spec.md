# API specification

The machine-readable contract is [`openapi.yaml`](./openapi.yaml); the frontend client is generated from it
(`npm run generate:api` in `frontend/`) and `OpenApiContractTest` fails the backend build if the running API drifts from it.
**Update this file and `openapi.yaml` before changing API code.**

## Conventions
- Base path: `/api`. JSON in and out.
- Authentication: `Authorization: Bearer <JWT>` (HS256 access token, `JWT_TTL_MINUTES`, default 60) issued by login,
  signup and refresh. Refresh tokens are opaque random strings (stored as SHA-256 hashes, `REFRESH_TOKEN_TTL_DAYS`,
  default 7) and are rotated on every refresh. Every authenticated request re-checks `users.active`; an inactive
  user gets `401`.
- Public endpoints (no token): `GET /api/health`, `GET /actuator/health`, `POST /api/v1/auth/login`,
  `POST /api/v1/auth/signup`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/password/forgot`,
  `POST /api/v1/auth/password/reset` (G13).
- Authorization: role check on every other endpoint via `@PreAuthorize` (`RoleExpressions`). Roles: `RECRUIT`, `MANAGER`, `ADMIN`.
- Errors: `application/problem+json` (RFC 9457) with `type`, `title`, `status`, `detail`, `instance`.
  - `400 Bad Request` — validation failed; `errors: [{field, message}]` lists the fields.
  - `401 Unauthorized` — no, invalid or expired credentials, or inactive account.
  - `403 Forbidden` — authenticated but wrong role.
  - `404 Not Found` — not found or outside the caller's scope (G17).
  - `409 Conflict` — duplicate data or invalid status transition.
- Lists: `?page=0&size=20&sort=field,dir` (max size 100) → `{ items, page, size, totalElements }` (`PageResponse<T>`).

## Current endpoints (implemented)

| Method | Path | Auth | Roles | Request → response |
| ------ | ---- | ---- | ----- | ------------------ |
| GET | `/api/health` | No | — | `200 {"status":"UP"}` |
| POST | `/api/v1/auth/login` | No | — | `{email, password}` → `200 AuthResponse`; `401` bad/inactive credentials |
| POST | `/api/v1/auth/signup` | No | — | `{email, password, fullName}` → `201 AuthResponse` (active `RECRUIT`); `409` duplicate email; `400` password policy (G11) |
| POST | `/api/v1/auth/refresh` | No | — | `{refreshToken}` → `200 AuthResponse` (old token revoked); `401` invalid/expired/revoked token or inactive user |
| POST | `/api/v1/auth/logout` | Yes | RECRUIT, MANAGER, ADMIN | optional `{refreshToken}` → `204` (token revoked) |
| GET | `/api/v1/auth/me` | Yes | RECRUIT, MANAGER, ADMIN | `200 UserProfile` |
| PUT | `/api/v1/auth/me` | Yes | RECRUIT, MANAGER, ADMIN | `{fullName}` → `200 UserProfile` |
| POST | `/api/v1/auth/password/change` | Yes | RECRUIT, MANAGER, ADMIN | `{currentPassword, newPassword}` → `204`; `400` wrong current password or policy |
| POST | `/api/v1/auth/password/forgot` | No | — | `{email}` → always `202` (G10) |
| POST | `/api/v1/auth/password/reset` | No | — | `{token, newPassword}` → `204`; `400` invalid/expired/used token |
| GET | `/api/v1/users` | Yes | ADMIN, MANAGER | Filters `role`, `active`, `managerId`, `q`; paged `200 PageResponse<UserProfile>` (ADMIN all; MANAGER team recruits) |
| POST | `/api/v1/users` | Yes | ADMIN | `{email, fullName, role, managerId?, startDate?, temporaryPassword}` → `201 UserProfile` (`mustChangePassword=true`); `409` duplicate email; `400` policy/manager validation |
| GET | `/api/v1/users/{id}` | Yes | ADMIN, MANAGER, RECRUIT | `200 UserProfile` (ADMIN all; MANAGER self + team; RECRUIT self; out-of-scope → `404`) |
| PUT | `/api/v1/users/{id}` | Yes | ADMIN | `{email, fullName, role, startDate?}` → `200 UserProfile`; `409` duplicate email; clears `managerId` if `role != RECRUIT` |
| PUT | `/api/v1/users/{id}/manager` | Yes | ADMIN | `{managerId}` (nullable) → `200 UserProfile`; target must be RECRUIT, non-null manager an active MANAGER (`400` otherwise) (G2) |
| PUT | `/api/v1/users/{id}/status` | Yes | ADMIN | `{active}` → `200 UserProfile`; deactivate / reactivate (prevents admin self-deactivation → `400`) (G3) |
| POST | `/api/v1/users/{id}/password-reset` | Yes | ADMIN | Issues reset token via `PasswordResetToken` + `ResetTokenSender` → `202` (`400` if inactive) (G10) |

`AuthResponse` = `{accessToken, refreshToken, tokenType: "Bearer", expiresIn (seconds), user: UserProfile}`.
`UserProfile` = `{id, email, fullName, role, managerId, managerName, startDate, active, mustChangePassword}` — never
the password hash. `GET /actuator/health` is also public for infrastructure probes.

Interactive docs (requires a token): `http://localhost:8080/swagger-ui.html`.

## Feature endpoints — `/api/v1` (implemented)

All MVP feature endpoints from [user-stories.md](./user-stories.md) are implemented and enforced against
[`openapi.yaml`](./openapi.yaml) by `OpenApiContractTest`; defaults referenced as `G<n>` are in
[requirements-gaps.md](./requirements-gaps.md).

- Base path `/api/v1`; JSON; errors `application/problem+json` (`400` validation with field errors, `401`, `403`,
  `404`, `409` conflict / invalid status transition).
- Auth: `Authorization: Bearer <JWT>` (G12). Only the public endpoints listed under Conventions skip it (G13).
- **Roles** is the `@PreAuthorize` check. **Scope** is the row-level rule applied in the service layer (G17):
  *own* = records the caller owns; *team* = own + records of recruits where `users.manager_id = caller`; *all* = no
  filter (private notes excepted). Out-of-scope IDs return `404`.
- Lists: `?page=&size=&sort=`, response `{ items, page, size, totalElements }` (G14).

### Auth

Implemented — see [Current endpoints](#current-endpoints-implemented).

### Users

Implemented — see [Current endpoints](#current-endpoints-implemented).

### Tasks

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/tasks` | ADMIN, MANAGER, RECRUIT | own / team / all. Filters `recruitId`, `status`, `category`, `dueBefore`, `overdue` |
| POST | `/api/v1/tasks` | ADMIN, MANAGER, RECRUIT | RECRUIT: `recruitId` = self; MANAGER: team recruit; ADMIN: any recruit (G15) |
| GET | `/api/v1/tasks/{id}` | ADMIN, MANAGER, RECRUIT | own / team / all |
| PUT | `/api/v1/tasks/{id}` | ADMIN, MANAGER, RECRUIT | RECRUIT only tasks they created; MANAGER team; ADMIN all |
| PATCH | `/api/v1/tasks/{id}/status` | ADMIN, MANAGER, RECRUIT | `{status}`; transitions per G5, else `409`; sets/clears `completedAt` |
| DELETE | `/api/v1/tasks/{id}` | ADMIN, MANAGER, RECRUIT | Same rule as PUT → `204` |

### Issues and comments

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/issues` | ADMIN, MANAGER, RECRUIT | own / team / all. Filters `status`, `priority`, `reporterId` |
| POST | `/api/v1/issues` | RECRUIT | `{title, description, priority, taskId?}`; assignee = caller's manager |
| GET | `/api/v1/issues/{id}` | ADMIN, MANAGER, RECRUIT | Participants (G7) |
| PUT | `/api/v1/issues/{id}` | ADMIN, RECRUIT | RECRUIT: reporter while `OPEN`; ADMIN any |
| PATCH | `/api/v1/issues/{id}/status` | ADMIN, MANAGER, RECRUIT | `{status}`; MANAGER team / ADMIN any transition; RECRUIT own `RESOLVED`→`CLOSED`/`OPEN` (G6) |
| DELETE | `/api/v1/issues/{id}` | ADMIN | `204` |
| GET | `/api/v1/issues/{id}/comments` | ADMIN, MANAGER, RECRUIT | Participants; oldest first |
| POST | `/api/v1/issues/{id}/comments` | ADMIN, MANAGER, RECRUIT | Participants; `{body}` → `201` |
| PUT | `/api/v1/issues/{id}/comments/{commentId}` | ADMIN, MANAGER, RECRUIT | Comment author only |
| DELETE | `/api/v1/issues/{id}/comments/{commentId}` | ADMIN, MANAGER, RECRUIT | Author, or any ADMIN → `204` |

### Feedback

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/feedback` | ADMIN, MANAGER, RECRUIT | Given or received by caller (MANAGER excludes anonymous; ADMIN masks anonymous authors). Filters `direction`, `recipientId`, `authorId` (never reveals others' anonymous entries) |
| POST | `/api/v1/feedback` | MANAGER, RECRUIT | `{recipientId, body, rating?, anonymous?}`; MANAGER → team recruit (`anonymous` rejected with 400), RECRUIT → own manager (may set `anonymous: true`); direction set by server (G8) |
| GET | `/api/v1/feedback/anonymous-summary` | ADMIN, MANAGER | K-anonymous summary (`k >= 3` active recruits in scope) of anonymous feedback with optional `from`, `to` dates; returns shuffled comment bodies only |
| GET | `/api/v1/feedback/{id}` | ADMIN, MANAGER, RECRUIT | Author, recipient, recipient's manager, ADMIN; anonymous entries return `404` to MANAGER and mask author for ADMIN |
| DELETE | `/api/v1/feedback/{id}` | ADMIN | Moderation only; feedback is immutable → `204` |

### Notes

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/notes` | ADMIN, MANAGER, RECRUIT | Own notes; MANAGER also team recruits' shared notes. Filters `authorId`, `from`, `to`, `q` |
| POST | `/api/v1/notes` | ADMIN, MANAGER, RECRUIT | `{entryDate, title, body, isPrivate}` (default `true`) → `201` |
| GET | `/api/v1/notes/{id}` | ADMIN, MANAGER, RECRUIT | Author; or MANAGER of author when shared (G9) |
| PUT | `/api/v1/notes/{id}` | ADMIN, MANAGER, RECRUIT | Author only |
| DELETE | `/api/v1/notes/{id}` | ADMIN, MANAGER, RECRUIT | Author only → `204` |

### Dashboard

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/dashboard/summary` | ADMIN, MANAGER, RECRUIT | Role-shaped counts (G16): own / team / all |
| GET | `/api/v1/dashboard/recruits` | ADMIN, MANAGER | Per-recruit completion %, overdue tasks, open issues; team / all |

### Reports

All accept `from`, `to` (dates) and `recruitId`; JSON by default, CSV with `Accept: text/csv` (G16).

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/reports/recruit-progress` | ADMIN, MANAGER | Tasks done/total, overdue, open issues per recruit; team / all |
| GET | `/api/v1/reports/tasks` | ADMIN, MANAGER | Task counts by category × status; team / all |
| GET | `/api/v1/reports/issues` | ADMIN, MANAGER | Open issues by age bucket and priority; team / all |
| GET | `/api/v1/reports/feedback` | ADMIN, MANAGER | Non-anonymous feedback count and average rating per recruit (JSON & CSV) plus k-anonymous `anonymousSummary` (JSON, suppressed when `recruitId` is set); team / all |

### Search

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/search` | ADMIN, MANAGER, RECRUIT | Global search across `TASK`, `ISSUE`, `FEEDBACK`, `NOTE`. Params: `q` (2..100 chars, required), `types` (optional list), `from`/`to` (dates), `limitPerType` (1..20, default 5). Returns grouped hits with plain-text snippets, 0-based `[start, end)` highlight spans, and deep-link `targetUrl`. Enforces role scoping, G9 private notes, and anonymous feedback exclusion. |
