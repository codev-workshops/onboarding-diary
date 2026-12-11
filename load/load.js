// TC-LOAD-002: Normal load — 50 VUs mixed workload (recruits list/create/update tasks and notes;
// managers view dashboard summary and recruits).
// Run: k6 run load/load.js
import { sleep } from "k6";
import { CREDENTIALS, thresholds } from "./config.js";
import {
  createNote,
  createTask,
  deleteNote,
  deleteTask,
  getDashboardRecruits,
  getDashboardSummary,
  listNotes,
  listTasks,
  login,
  randomCategory,
  updateNote,
  updateTask,
  updateTaskStatus,
} from "./lib.js";

const TARGET_VUS = Number(__ENV.TARGET_VUS || 50);

export const options = {
  scenarios: {
    normal_load: {
      executor: "ramping-vus",
      startVUs: 0,
      stages: [
        { duration: __ENV.RAMP_UP || "30s", target: TARGET_VUS },
        { duration: __ENV.HOLD || "1m", target: TARGET_VUS },
        { duration: __ENV.RAMP_DOWN || "15s", target: 0 },
      ],
    },
  },
  thresholds,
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

function runRecruitIteration(token) {
  listTasks(token, "?page=0&size=20");
  listNotes(token, "?page=0&size=20");

  // ~30% write traffic: create, update, transition status, and clean up a task and a note.
  if (Math.random() < 0.3) {
    const suffix = `${__VU}-${__ITER}`;
    const category = randomCategory();

    const createdTask = createTask(token, {
      title: `Load task ${suffix}`,
      description: "Created by k6 TC-LOAD-002",
      category,
      dueDate: "2026-12-31",
    });
    if (createdTask.id) {
      updateTask(token, createdTask.id, {
        title: `Load task ${suffix} updated`,
        description: "Updated by k6 TC-LOAD-002",
        category,
        dueDate: "2026-12-31",
      });
      updateTaskStatus(token, createdTask.id, "IN_PROGRESS");
      deleteTask(token, createdTask.id);
    }

    const createdNote = createNote(token, {
      title: `Load note ${suffix}`,
      body: "Created by k6 TC-LOAD-002",
      isPrivate: true,
    });
    if (createdNote.id) {
      updateNote(token, createdNote.id, {
        title: `Load note ${suffix} updated`,
        body: "Updated by k6 TC-LOAD-002",
        isPrivate: false,
      });
      deleteNote(token, createdNote.id);
    }
  } else {
    getDashboardSummary(token);
  }
}

function runManagerIteration(token) {
  getDashboardSummary(token);
  getDashboardRecruits(token);
  listTasks(token, "?page=0&size=20");
}

export default function (data) {
  // 70% recruit VUs, 30% manager VUs.
  if (__VU % 10 < 7) {
    runRecruitIteration(data.recruitToken);
  } else {
    runManagerIteration(data.managerToken);
  }
  sleep(1);
}
