# Load tests (k6)

k6 performance and load tests for the Onboarding Diary API (`TC-LOAD-001`..`TC-LOAD-003` in `docs/test-plan.md`).

All scripts target `BASE_URL` (default `http://localhost:8080`) and read credentials from environment variables, falling back to the local dev seed accounts documented in `docs/local-setup.md` when the backend runs with `SPRING_PROFILES_ACTIVE=dev`.

## Scripts

| ID | Script | Workload | Thresholds | Command |
| --- | --- | --- | --- | --- |
| `TC-LOAD-001` | `smoke.js` | 1 VU, 30 s: login → dashboard summary → list tasks | p95 < 500 ms, < 1% errors, > 99% checks | `k6 run load/smoke.js` |
| `TC-LOAD-002` | `load.js` | 50 VUs mixed (70% recruits listing/creating/updating tasks & notes; 30% managers viewing dashboard summary & recruits) | p95 < 500 ms, < 1% errors, > 99% checks | `k6 run load/load.js` |
| `TC-LOAD-003` | `stress.js` | Step ramp 50 → 100 → 150 → 200 VUs including `/api/v1/reports/recruit-progress` and `/api/v1/reports/tasks` | 0 `5xx` below 50 VUs (`server_errors_below_50_vus == 0`), < 1% errors below 50 VUs | `k6 run load/stress.js` |

## Environment variables

| Variable | Default | Description |
| --- | --- | --- |
| `BASE_URL` | `http://localhost:8080` | Backend base URL |
| `RECRUIT_EMAIL` | `recruit@onboarding.local` | Recruit account email |
| `MANAGER_EMAIL` | `manager@onboarding.local` | Manager account email |
| `ADMIN_EMAIL` | `admin@onboarding.local` | Admin account email |
| `LOAD_PASSWORD` | dev seed password | Shared password override for all accounts |
| `RECRUIT_PASSWORD` | `LOAD_PASSWORD` | Recruit-specific password override |
| `MANAGER_PASSWORD` | `LOAD_PASSWORD` | Manager-specific password override |
| `DURATION` | `30s` | Smoke test duration (`smoke.js`) |
| `TARGET_VUS` | `50` | Peak VUs for `load.js` |
| `RAMP_UP` / `HOLD` / `RAMP_DOWN` | `30s` / `1m` / `15s` | Stage durations for `load.js` |

> Note: Local runs against the H2 in-memory database are only a guide; re-baseline against a production-like database.
