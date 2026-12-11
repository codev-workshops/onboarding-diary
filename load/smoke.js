// TC-LOAD-001: Smoke test — 1 VU for 30s (login -> dashboard summary -> list tasks).
// Run: k6 run load/smoke.js
import { sleep } from "k6";
import { CREDENTIALS, thresholds } from "./config.js";
import { getDashboardSummary, listTasks, login } from "./lib.js";

export const options = {
  vus: 1,
  duration: __ENV.DURATION || "30s",
  thresholds,
};

export default function () {
  const { token } = login(CREDENTIALS.recruit.email, CREDENTIALS.recruit.password, "recruit");
  if (!token) {
    sleep(1);
    return;
  }

  getDashboardSummary(token);
  listTasks(token, "?page=0&size=20");
  sleep(1);
}
