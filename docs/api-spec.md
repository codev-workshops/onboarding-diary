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
| GET | `/api/v1/issues` | Yes | ADMIN, MANAGER, RECRUIT | `?status=&priority=&reporterId=&page=&size=&sort=` → `200 PageResponse<IssueDto>` (own / team / all) |
| POST | `/api/v1/issues` | Yes | RECRUIT | `{title, description, priority?, taskId?}` → `201 IssueDto`; `assigneeId` = caller's manager |
| GET | `/api/v1/issues/{id}` | Yes | ADMIN, MANAGER, RECRUIT | `200 IssueDto`; participants only (G7); out-of-scope → `404` |
| PUT | `/api/v1/issues/{id}` | Yes | ADMIN, RECRUIT | `{title, description, priority?, taskId?}` → `200 IssueDto`; RECRUIT only if reporter while `OPEN` (`409` otherwise); ADMIN any |
| PATCH | `/api/v1/issues/{id}/status` | Yes | ADMIN, MANAGER, RECRUIT | `{status}` → `200 IssueDto`; G6 transitions (`409` invalid); RECRUIT own `RESOLVED`→`CLOSED`/`OPEN` only (`403` otherwise); entering `RESOLVED` sets `resolvedAt` |
| DELETE | `/api/v1/issues/{id}` | Yes | ADMIN | `204`; `404` if not found |
| GET | `/api/v1/issues/{id}/comments` | Yes | ADMIN, MANAGER, RECRUIT | `?page=&size=&sort=` → `200 PageResponse<IssueCommentDto>`; participants only, oldest first |
| POST | `/api/v1/issues/{id}/comments` | Yes | ADMIN, MANAGER, RECRUIT | `{body}` → `201 IssueCommentDto`; participants only |
| PUT | `/api/v1/issues/{id}/comments/{commentId}` | Yes | ADMIN, MANAGER, RECRUIT | `{body}` → `200 IssueCommentDto`; comment author only (`403` otherwise) |
| DELETE | `/api/v1/issues/{id}/comments/{commentId}` | Yes | ADMIN, MANAGER, RECRUIT | `204`; comment author or ADMIN only (`403` otherwise) |

`AuthResponse` = `{accessToken, refreshToken, tokenType: "Bearer", expiresIn (seconds), user: UserProfile}`.
`UserProfile` = `{id, email, fullName, role, managerId, managerName, startDate, active, mustChangePassword}` — never
the password hash. `GET /actuator/health` is also public for infrastructure probes.

Interactive docs (requires a token): `http://localhost:8080/swagger-ui.html`.

## Planned endpoints — `/api/v1` (design, not implemented)

Design for the MVP features in [user-stories.md](./user-stories.md); defaults referenced as `G<n>` are in
[requirements-gaps.md](./requirements-gaps.md). Each feature PR adds its rows to `openapi.yaml` and moves them into the
"Current endpoints" table above.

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

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/users` | ADMIN, MANAGER | ADMIN all; MANAGER team recruits. Filters `role`, `active`, `managerId`, `q` |
| POST | `/api/v1/users` | ADMIN | `{email, fullName, role, managerId?, startDate?, temporaryPassword}` → `201` |
| GET | `/api/v1/users/{id}` | ADMIN, MANAGER, RECRUIT | ADMIN all; MANAGER self + team; RECRUIT self |
| PUT | `/api/v1/users/{id}` | ADMIN | Update name, email, role, start date |
| PUT | `/api/v1/users/{id}/manager` | ADMIN | `{managerId}` (or `null`); target must be RECRUIT, manager an active MANAGER (G2) |
| PUT | `/api/v1/users/{id}/status` | ADMIN | `{active}` — deactivate / reactivate (G3) |
| POST | `/api/v1/users/{id}/password-reset` | ADMIN | Issues a reset token for the user → `202` (G10) |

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

Implemented — see [Current endpoints](#current-endpoints-implemented).

### Feedback

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| GET | `/api/v1/feedback` | ADMIN, MANAGER, RECRUIT | Given or received by caller (MANAGER also team); ADMIN all. Filters `direction`, `recipientId`, `authorId` |
| POST | `/api/v1/feedback` | MANAGER, RECRUIT | `{recipientId, body, rating?}`; MANAGER → team recruit, RECRUIT → own manager; direction set by server (G8) |
| GET | `/api/v1/feedback/{id}` | ADMIN, MANAGER, RECRUIT | Author, recipient, recipient's manager, ADMIN |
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
| GET | `/api/v1/reports/feedback` | ADMIN, MANAGER | Feedback count and average rating per recruit; team / all |
