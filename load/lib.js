// Shared HTTP helpers and checks for Onboarding Diary k6 load scripts.
import http from "k6/http";
import { check } from "k6";
import { BASE_URL, TASK_CATEGORIES } from "./config.js";

function buildParams(token, name, extraTags = {}, extraHeaders = {}) {
  const headers = {
    Accept: "application/json",
    ...extraHeaders,
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  return {
    headers,
    tags: { name, ...extraTags },
  };
}

export function randomCategory() {
  return TASK_CATEGORIES[Math.floor(Math.random() * TASK_CATEGORIES.length)];
}

export function login(email, password, roleLabel = "user", extraTags = {}) {
  const res = http.post(
    `${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({ email, password }),
    buildParams(null, "POST /api/v1/auth/login", extraTags, {
      "Content-Type": "application/json",
    }),
  );
  check(res, {
    [`${roleLabel} login is 200`]: (r) => r.status === 200,
    [`${roleLabel} login returns accessToken`]: (r) => r.status === 200 && Boolean(r.json("accessToken")),
  });
  return {
    res,
    token: res.status === 200 ? res.json("accessToken") : null,
  };
}

export function getHealth(extraTags = {}) {
  const res = http.get(`${BASE_URL}/api/health`, buildParams(null, "GET /api/health", extraTags));
  check(res, {
    "health is 200": (r) => r.status === 200,
    "health body is UP": (r) => r.status === 200 && r.json("status") === "UP",
  });
  return res;
}

export function getDashboardSummary(token, extraTags = {}) {
  const res = http.get(
    `${BASE_URL}/api/v1/dashboard/summary`,
    buildParams(token, "GET /api/v1/dashboard/summary", extraTags),
  );
  check(res, {
    "dashboard summary is 200": (r) => r.status === 200,
    "dashboard summary has tasksByStatus": (r) => r.status === 200 && r.json("tasksByStatus") !== undefined,
  });
  return res;
}

export function getDashboardRecruits(token, extraTags = {}) {
  const res = http.get(
    `${BASE_URL}/api/v1/dashboard/recruits`,
    buildParams(token, "GET /api/v1/dashboard/recruits", extraTags),
  );
  check(res, {
    "dashboard recruits is 200": (r) => r.status === 200,
    "dashboard recruits has items": (r) => r.status === 200 && Array.isArray(r.json("items")),
  });
  return res;
}

export function listTasks(token, query = "", extraTags = {}) {
  const res = http.get(
    `${BASE_URL}/api/v1/tasks${query}`,
    buildParams(token, "GET /api/v1/tasks", extraTags),
  );
  check(res, {
    "list tasks is 200": (r) => r.status === 200,
    "list tasks has items": (r) => r.status === 200 && Array.isArray(r.json("items")),
  });
  return res;
}

export function createTask(token, payload, extraTags = {}) {
  const res = http.post(
    `${BASE_URL}/api/v1/tasks`,
    JSON.stringify(payload),
    buildParams(token, "POST /api/v1/tasks", extraTags, {
      "Content-Type": "application/json",
    }),
  );
  check(res, {
    "create task is 201": (r) => r.status === 201,
    "create task has id": (r) => r.status === 201 && Boolean(r.json("id")),
  });
  return {
    res,
    id: res.status === 201 ? res.json("id") : null,
  };
}

export function updateTask(token, id, payload, extraTags = {}) {
  const res = http.put(
    `${BASE_URL}/api/v1/tasks/${id}`,
    JSON.stringify(payload),
    buildParams(token, "PUT /api/v1/tasks/:id", extraTags, {
      "Content-Type": "application/json",
    }),
  );
  check(res, {
    "update task is 200": (r) => r.status === 200,
  });
  return res;
}

export function updateTaskStatus(token, id, status, extraTags = {}) {
  const res = http.patch(
    `${BASE_URL}/api/v1/tasks/${id}/status`,
    JSON.stringify({ status }),
    buildParams(token, "PATCH /api/v1/tasks/:id/status", extraTags, {
      "Content-Type": "application/json",
    }),
  );
  check(res, {
    "update task status is 200": (r) => r.status === 200,
  });
  return res;
}

export function deleteTask(token, id, extraTags = {}) {
  const res = http.del(
    `${BASE_URL}/api/v1/tasks/${id}`,
    null,
    buildParams(token, "DELETE /api/v1/tasks/:id", extraTags),
  );
  check(res, {
    "delete task is 204": (r) => r.status === 204,
  });
  return res;
}

export function listNotes(token, query = "", extraTags = {}) {
  const res = http.get(
    `${BASE_URL}/api/v1/notes${query}`,
    buildParams(token, "GET /api/v1/notes", extraTags),
  );
  check(res, {
    "list notes is 200": (r) => r.status === 200,
    "list notes has items": (r) => r.status === 200 && Array.isArray(r.json("items")),
  });
  return res;
}

export function createNote(token, payload, extraTags = {}) {
  const res = http.post(
    `${BASE_URL}/api/v1/notes`,
    JSON.stringify(payload),
    buildParams(token, "POST /api/v1/notes", extraTags, {
      "Content-Type": "application/json",
    }),
  );
  check(res, {
    "create note is 201": (r) => r.status === 201,
    "create note has id": (r) => r.status === 201 && Boolean(r.json("id")),
  });
  return {
    res,
    id: res.status === 201 ? res.json("id") : null,
  };
}

export function updateNote(token, id, payload, extraTags = {}) {
  const res = http.put(
    `${BASE_URL}/api/v1/notes/${id}`,
    JSON.stringify(payload),
    buildParams(token, "PUT /api/v1/notes/:id", extraTags, {
      "Content-Type": "application/json",
    }),
  );
  check(res, {
    "update note is 200": (r) => r.status === 200,
  });
  return res;
}

export function deleteNote(token, id, extraTags = {}) {
  const res = http.del(
    `${BASE_URL}/api/v1/notes/${id}`,
    null,
    buildParams(token, "DELETE /api/v1/notes/:id", extraTags),
  );
  check(res, {
    "delete note is 204": (r) => r.status === 204,
  });
  return res;
}

export function getRecruitProgressReport(token, accept = "application/json", extraTags = {}) {
  const res = http.get(
    `${BASE_URL}/api/v1/reports/recruit-progress`,
    buildParams(token, "GET /api/v1/reports/recruit-progress", extraTags, { Accept: accept }),
  );
  check(res, {
    "recruit-progress report is 200": (r) => r.status === 200,
  });
  return res;
}

export function getTasksReport(token, accept = "application/json", extraTags = {}) {
  const res = http.get(
    `${BASE_URL}/api/v1/reports/tasks`,
    buildParams(token, "GET /api/v1/reports/tasks", extraTags, { Accept: accept }),
  );
  check(res, {
    "tasks report is 200": (r) => r.status === 200,
  });
  return res;
}
