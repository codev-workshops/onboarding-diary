# Load tests (k6)

Scripts only — not run in bootstrap CI. All scripts share thresholds from `config.js`
(p95 < 500 ms, < 1% failed requests, > 99% checks passing) and target `BASE_URL`
(default `http://localhost:8080`).

| Script      | Shape                       | Command               |
| ----------- | --------------------------- | --------------------- |
| `smoke.js`  | 1 VU, 30 s                  | `k6 run load/smoke.js`  |
| `load.js`   | ramp to 50 VUs, hold 3 min  | `k6 run load/load.js`   |
| `stress.js` | step to 200 VUs             | `k6 run load/stress.js` |

H2 in-memory numbers are only a guide; re-baseline on a production-like database.
