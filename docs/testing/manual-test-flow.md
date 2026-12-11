# Manual test flow

> Bootstrap version (~5 minutes). The full 20-minute walkthrough — recruit signs up → manager downloads reports → admin
> deactivates a user — is written as those features land.

Start backend and frontend as in [`../local-setup.md`](../local-setup.md).

| Step | Action | Expected result | Test case | Pass/Fail |
| ---- | ------ | --------------- | --------- | --------- |
| 1 | `curl -i http://localhost:8080/api/health` | `HTTP/1.1 200`, `{"status":"UP"}` | TC-SMOKE-002 | |
| 2 | `curl -i http://localhost:8080/api/ping` | `HTTP/1.1 401`, `Content-Type: application/problem+json` | TC-SMOKE-003 | |
| 3 | Open http://localhost:3000 | Header "Onboarding Diary", welcome heading, API status card | TC-SMOKE-001 | |
| 4 | Look at the API status badge | Shows `UP` (green) | TC-SMOKE-001 | |
| 5 | Stop the backend, click Retry | Badge shows `Unavailable` (red) with Retry button | TC-UI-001 | |
| 6 | Restart the backend, click Retry | Badge returns to `UP` | TC-SMOKE-001 | |
| 7 | Resize to phone width (DevTools, 390 px) | Layout stacks, no horizontal scroll | TC-UI-002 | |
