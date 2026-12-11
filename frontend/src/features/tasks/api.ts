import createClient from "openapi-fetch";
import { authFetch } from "@/lib/api/client";
import type { ProblemDetail } from "@/lib/api/errors";
import { unwrap } from "@/lib/api/errors";
import type { components } from "@/lib/api/schema";

export const TASK_CATEGORIES = [
  "ORIENTATION",
  "TRAINING",
  "ACCESS_SETUP",
  "DOCUMENTATION",
  "MEETING",
  "PROJECT",
  "OTHER",
] as const;

export type TaskCategory = (typeof TASK_CATEGORIES)[number];

export const TASK_STATUSES = ["TODO", "IN_PROGRESS", "BLOCKED", "DONE"] as const;

export type TaskStatus = (typeof TASK_STATUSES)[number];

export const TASK_CATEGORY_LABELS: Record<TaskCategory, string> = {
  ORIENTATION: "Orientation",
  TRAINING: "Training",
  ACCESS_SETUP: "Access setup",
  DOCUMENTATION: "Documentation",
  MEETING: "Meeting",
  PROJECT: "Project",
  OTHER: "Other",
};

export const TASK_STATUS_LABELS: Record<TaskStatus, string> = {
  TODO: "To do",
  IN_PROGRESS: "In progress",
  BLOCKED: "Blocked",
  DONE: "Done",
};

export type TaskStatusAction = {
  targetStatus: TaskStatus;
  label: string;
  testIdSuffix: string;
  variant: "primary" | "secondary";
};

/** Allowed task status transitions per G5. */
export const TASK_STATUS_ACTIONS: Record<TaskStatus, TaskStatusAction[]> = {
  TODO: [
    { targetStatus: "IN_PROGRESS", label: "Start", testIdSuffix: "start", variant: "primary" },
    { targetStatus: "BLOCKED", label: "Block", testIdSuffix: "block", variant: "secondary" },
  ],
  IN_PROGRESS: [
    { targetStatus: "DONE", label: "Mark done", testIdSuffix: "done", variant: "primary" },
    { targetStatus: "BLOCKED", label: "Block", testIdSuffix: "block", variant: "secondary" },
  ],
  BLOCKED: [{ targetStatus: "IN_PROGRESS", label: "Start", testIdSuffix: "start", variant: "primary" }],
  DONE: [{ targetStatus: "IN_PROGRESS", label: "Reopen", testIdSuffix: "reopen", variant: "secondary" }],
};

export type TaskResponse = {
  id: number;
  recruitId: number;
  recruitName?: string;
  createdBy: number;
  createdByName?: string;
  title: string;
  description: string | null;
  category: TaskCategory;
  status: TaskStatus;
  dueDate: string | null;
  overdue?: boolean;
  completedAt: string | null;
  createdAt: string;
  updatedAt: string;
};

export type PageResponse<T> = {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
};

export type CreateTaskRequest = {
  recruitId?: number;
  title: string;
  description?: string | null;
  category: TaskCategory;
  dueDate?: string | null;
};

export type UpdateTaskRequest = {
  title: string;
  description?: string | null;
  category: TaskCategory;
  dueDate?: string | null;
};

export type UpdateTaskStatusRequest = {
  status: TaskStatus;
};

export type ListTasksParams = {
  page?: number;
  size?: number;
  sort?: string;
  recruitId?: number;
  status?: TaskStatus;
  category?: TaskCategory;
  dueBefore?: string;
  overdue?: boolean;
};

export type RecruitOption = Pick<components["schemas"]["UserProfile"], "id" | "fullName" | "email" | "managerId">;

/** OpenAPI-shaped paths matching docs/api-spec.md `/api/v1/tasks*` (and `/api/v1/users` recruit lookup). */
export interface TasksPaths {
  "/api/v1/tasks": {
    get: {
      parameters: {
        query?: ListTasksParams;
      };
      responses: {
        200: { content: { "application/json": PageResponse<TaskResponse> } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
      };
    };
    post: {
      requestBody: { content: { "application/json": CreateTaskRequest } };
      responses: {
        201: { content: { "application/json": TaskResponse } };
        400: { content: { "application/problem+json": ProblemDetail } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/tasks/{id}": {
    get: {
      parameters: { path: { id: number } };
      responses: {
        200: { content: { "application/json": TaskResponse } };
        401: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
      };
    };
    put: {
      parameters: { path: { id: number } };
      requestBody: { content: { "application/json": UpdateTaskRequest } };
      responses: {
        200: { content: { "application/json": TaskResponse } };
        400: { content: { "application/problem+json": ProblemDetail } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
      };
    };
    delete: {
      parameters: { path: { id: number } };
      responses: {
        204: { content?: never };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/tasks/{id}/status": {
    patch: {
      parameters: { path: { id: number } };
      requestBody: { content: { "application/json": UpdateTaskStatusRequest } };
      responses: {
        200: { content: { "application/json": TaskResponse } };
        400: { content: { "application/problem+json": ProblemDetail } };
        401: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
        409: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/users": {
    get: {
      parameters: {
        query?: {
          role?: "ADMIN" | "MANAGER" | "RECRUIT";
          active?: boolean;
          page?: number;
          size?: number;
        };
      };
      responses: {
        200: { content: { "application/json": PageResponse<RecruitOption> } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
}

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

export const tasksClient = createClient<TasksPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

export function listTasks(params: ListTasksParams) {
  return unwrap(tasksClient.GET("/api/v1/tasks", { params: { query: params } }));
}

export function createTask(body: CreateTaskRequest) {
  return unwrap(tasksClient.POST("/api/v1/tasks", { body }));
}

export function updateTask(id: number, body: UpdateTaskRequest) {
  return unwrap(tasksClient.PUT("/api/v1/tasks/{id}", { params: { path: { id } }, body }));
}

export function updateTaskStatus(id: number, body: UpdateTaskStatusRequest) {
  return unwrap(tasksClient.PATCH("/api/v1/tasks/{id}/status", { params: { path: { id } }, body }));
}

export function deleteTask(id: number) {
  return unwrap(tasksClient.DELETE("/api/v1/tasks/{id}", { params: { path: { id } } }));
}

export function listRecruits() {
  return unwrap(tasksClient.GET("/api/v1/users", { params: { query: { role: "RECRUIT", active: true, size: 100 } } }));
}

/** Task is overdue when dueDate < today (UTC YYYY-MM-DD) and status !== DONE (G18). */
export function isTaskOverdue(task: Pick<TaskResponse, "dueDate" | "status" | "overdue">): boolean {
  if (typeof task.overdue === "boolean") return task.overdue;
  if (!task.dueDate || task.status === "DONE") return false;
  const today = new Date().toISOString().slice(0, 10);
  return task.dueDate < today;
}
