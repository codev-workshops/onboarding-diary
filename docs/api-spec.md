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

## Endpoints

| Method | Path              | Auth | Roles                    | Response                      |
| ------ | ----------------- | ---- | ------------------------ | ----------------------------- |
| GET    | `/api/health`     | No   | —                        | `200 {"status":"UP"}`         |
| GET    | `/api/ping`       | Yes  | RECRUIT, MANAGER, ADMIN  | `200 {"status":"ok","user"}`  |
| GET    | `/api/admin/ping` | Yes  | ADMIN                    | `200 {"status":"ok","user"}`  |

`/api/ping` and `/api/admin/ping` are placeholders that prove the role-check plumbing; they will be removed once real
endpoints exist. `GET /actuator/health` is also public for infrastructure probes.

Interactive docs (requires login once auth exists): `http://localhost:8080/swagger-ui.html`.
