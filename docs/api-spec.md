# API specification

The machine-readable contract is [`openapi.yaml`](./openapi.yaml); the frontend client is generated from it
(`npm run generate:api` in `frontend/`) and `OpenApiContractTest` fails the backend build if the running API drifts from it.
**Update this file and `openapi.yaml` before changing API code.**

## Conventions
- Base path: `/api`. JSON in and out.
- Authentication: required for every endpoint except health. Login/token issuance is not built yet (next session); the
  contract declares a bearer scheme as the planned mechanism.
- Authorization: role check on every endpoint via `@PreAuthorize` (`RoleExpressions`). Roles: `RECRUIT`, `MANAGER`, `ADMIN`.
- Errors: `application/problem+json` (RFC 9457) with `type`, `title`, `status`, `detail`, `instance`.
  - `401 Unauthorized` — no or invalid credentials.
  - `403 Forbidden` — authenticated but wrong role.

## Current endpoints (bootstrap, implemented)

| Method | Path              | Auth | Roles                    | Response                      |
| ------ | ----------------- | ---- | ------------------------ | ----------------------------- |
| GET    | `/api/health`     | No   | —                        | `200 {"status":"UP"}`         |
| GET    | `/api/ping`       | Yes  | RECRUIT, MANAGER, ADMIN  | `200 {"status":"ok","user"}`  |
| GET    | `/api/admin/ping` | Yes  | ADMIN                    | `200 {"status":"ok","user"}`  |

`/api/ping` and `/api/admin/ping` are placeholders that prove the role-check plumbing; they will be removed once real
endpoints exist. `GET /actuator/health` is also public for infrastructure probes.

Interactive docs (requires login once auth exists): `http://localhost:8080/swagger-ui.html`.

## Planned endpoints — `/api/v1` (design, not implemented)

Design for the MVP features in [user-stories.md](./user-stories.md); defaults referenced as `G<n>` are in
[requirements-gaps.md](./requirements-gaps.md). Each feature PR adds its rows to `openapi.yaml` and moves them into the
"Current endpoints" table above.

- Base path `/api/v1`; JSON; errors `application/problem+json` (`400` validation with field errors, `401`, `403`,
  `404`, `409` conflict / invalid status transition).
- Auth: `Authorization: Bearer <JWT>` (G12). **Public** rows are the only unauthenticated endpoints (G13).
- **Roles** is the `@PreAuthorize` check. **Scope** is the row-level rule applied in the service layer (G17):
  *own* = records the caller owns; *team* = own + records of recruits where `users.manager_id = caller`; *all* = no
  filter (private notes excepted). Out-of-scope IDs return `404`.
- Lists: `?page=&size=&sort=`, response `{ items, page, size, totalElements }` (G14).

### Auth

| Method | Path | Roles | Scope / notes |
| ------ | ---- | ----- | ------------- |
| POST | `/api/v1/auth/login` | Public | Body `{email, password}` → `{accessToken, expiresIn, user}`; `401` on bad/inactive credentials |
| POST | `/api/v1/auth/logout` | ADMIN, MANAGER, RECRUIT | `204`; client discards token (stateless) |
| GET | `/api/v1/auth/me` | ADMIN, MANAGER, RECRUIT | Current user profile incl. `mustChangePassword`, manager |
| POST | `/api/v1/auth/password/change` | ADMIN, MANAGER, RECRUIT | `{currentPassword, newPassword}` → `204` (G11) |
| POST | `/api/v1/auth/password/forgot` | Public | `{email}` → always `202` (G10) |
| POST | `/api/v1/auth/password/reset` | Public | `{token, newPassword}` → `204`; `400` invalid/expired/used token |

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
