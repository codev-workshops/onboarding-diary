// TC-LOAD-003: Stress test — step ramp up to 200 VUs including report generation
// (/api/v1/reports/recruit-progress and /api/v1/reports/tasks) to identify breaking point.
// Asserts zero 5xx responses below 50 VUs.
// Run: k6 run load/stress.js
import { sleep } from "k6";
import exec from "k6/execution";
import { Counter } from "k6/metrics";
import { CREDENTIALS } from "./config.js";
import {
  createTask,
  deleteTask,
  getDashboardRecruits,
  getDashboardSummary,
  getRecruitProgressReport,
  getTasksReport,
  listNotes,
  listTasks,
  login,
  randomCategory,
  updateTaskStatus,
} from "./lib.js";

const serverErrorsBelow50VUs = new Counter("server_errors_below_50_vus");

export const options = {
  scenarios: {
    stress: {
      executor: "ramping-vus",
      startVUs: 0,
      stages: [
        { duration: __ENV.STAGE_50 || "30s", target: 50 },
        { duration: __ENV.STAGE_100 || "1m", target: 100 },
        { duration: __ENV.STAGE_150 || "1m", target: 150 },
        { duration: __ENV.STAGE_200 || "1m", target: 200 },
        { duration: __ENV.STAGE_DOWN || "30s", target: 0 },
      ],
    },
  },
  thresholds: {
    server_errors_below_50_vus: ["count==0"],
    "http_req_failed{tier:below_50}": ["rate<0.01"],
  },
};

export function setup() {
  const recruit = login(CREDENTIALS.recruit.email, CREDENTIALS.recruit.password, "recruit");
  const manager = login(CREDENTIALS.manager.email, CREDENTIALS.manager.password, "manager");
  if (!recruit.token || !manager.token) {
    throw new Error("Setup login failed for recruit or manager account");
  }
  return {
    recruitToken: recruit.token,
    managerToken: manager.token,
  };
}

function recordIf5xxBelow50(res, activeVUs) {
  if (activeVUs < 50 && res && res.status >= 500) {
    serverErrorsBelow50VUs.add(1);
  }
}

export default function (data) {
  const activeVUs = exec.instance.vusActive;
  const tags = { tier: activeVUs < 50 ? "below_50" : "stress" };

  // 60% recruit traffic, 40% manager traffic (including report generation).
  if (__VU % 10 < 6) {
    recordIf5xxBelow50(listTasks(data.recruitToken, "?page=0&size=20", tags), activeVUs);
    recordIf5xxBelow50(listNotes(data.recruitToken, "?page=0&size=20", tags), activeVUs);
    recordIf5xxBelow50(getDashboardSummary(data.recruitToken, tags), activeVUs);

    if (Math.random() < 0.25) {
      const created = createTask(
        data.recruitToken,
        {
          title: `Stress task ${__VU}-${__ITER}`,
          description: "Created by k6 TC-LOAD-003",
          category: randomCategory(),
          dueDate: "2026-12-31",
        },
        tags,
      );
      recordIf5xxBelow50(created.res, activeVUs);
      if (created.id) {
        recordIf5xxBelow50(updateTaskStatus(data.recruitToken, created.id, "IN_PROGRESS", tags), activeVUs);
        recordIf5xxBelow50(deleteTask(data.recruitToken, created.id, tags), activeVUs);
      }
    }
  } else {
    recordIf5xxBelow50(getDashboardSummary(data.managerToken, tags), activeVUs);
    recordIf5xxBelow50(getDashboardRecruits(data.managerToken, tags), activeVUs);
    const accept = Math.random() < 0.25 ? "text/csv" : "application/json";
    recordIf5xxBelow50(getRecruitProgressReport(data.managerToken, accept, tags), activeVUs);
    recordIf5xxBelow50(getTasksReport(data.managerToken, accept, tags), activeVUs);
  }

  sleep(0.5);
}
