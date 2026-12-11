import { http, HttpResponse } from "msw";
import type {
  CreateTaskRequest,
  PageResponse,
  RecruitOption,
  TaskCategory,
  TaskResponse,
  TaskStatus,
  UpdateTaskRequest,
  UpdateTaskStatusRequest,
} from "@/features/tasks/api";
import { problem } from "./problem";

type Role = "ADMIN" | "MANAGER" | "RECRUIT";

type MockDirectoryUser = {
  id: number;
  email: string;
  fullName: string;
  role: Role;
  managerId: number | null;
};

const DIRECTORY: MockDirectoryUser[] = [
  { id: 1, email: "admin@onboarding.local", fullName: "Ada Admin", role: "ADMIN", managerId: null },
  { id: 2, email: "manager@onboarding.local", fullName: "Morgan Manager", role: "MANAGER", managerId: null },
  { id: 3, email: "recruit@onboarding.local", fullName: "Riley Recruit", role: "RECRUIT", managerId: 2 },
  { id: 104, email: "alex.newhire@onboarding.local", fullName: "Alex Newhire", role: "RECRUIT", managerId: 2 },
  { id: 105, email: "casey.other@onboarding.local", fullName: "Casey Other", role: "RECRUIT", managerId: 99 },
];

const ALLOWED_TRANSITIONS: Record<TaskStatus, readonly TaskStatus[]> = {
  TODO: ["IN_PROGRESS", "BLOCKED"],
  IN_PROGRESS: ["DONE", "BLOCKED"],
  BLOCKED: ["IN_PROGRESS"],
  DONE: ["IN_PROGRESS"],
};

function todayIso() {
  return new Date().toISOString().slice(0, 10);
}

function daysFromToday(offsetDays: number) {
  const date = new Date();
  date.setUTCDate(date.getUTCDate() + offsetDays);
  return date.toISOString().slice(0, 10);
}

function computeOverdue(task: Pick<TaskResponse, "dueDate" | "status">) {
  return Boolean(task.dueDate) && task.status !== "DONE" && (task.dueDate as string) < todayIso();
}

function userName(id: number) {
  return DIRECTORY.find((u) => u.id === id)?.fullName ?? `User #${id}`;
}

function seedTasks(): TaskResponse[] {
  const now = "2026-01-10T09:00:00Z";
  const raw: Omit<TaskResponse, "recruitName" | "createdByName" | "overdue">[] = [
    {
      id: 1,
      recruitId: 3,
      createdBy: 3,
      title: "Set up local dev environment",
      description: "Install Java 21, Node 26, and verify the backend starts locally.",
      category: "ACCESS_SETUP",
      status: "TODO",
      dueDate: daysFromToday(-3),
      completedAt: null,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: 2,
      recruitId: 3,
      createdBy: 2,
      title: "Complete security training",
      description: "Finish the mandatory onboarding security module.",
      category: "TRAINING",
      status: "IN_PROGRESS",
      dueDate: daysFromToday(4),
      completedAt: null,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: 3,
      recruitId: 3,
      createdBy: 3,
      title: "Request VPN certificate",
      description: "Waiting on IT ticket approval.",
      category: "ACCESS_SETUP",
      status: "BLOCKED",
      dueDate: daysFromToday(2),
      completedAt: null,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: 4,
      recruitId: 3,
      createdBy: 2,
      title: "Attend welcome orientation",
      description: "Join the company overview session.",
      category: "ORIENTATION",
      status: "DONE",
      dueDate: daysFromToday(-5),
      completedAt: "2026-01-08T15:30:00Z",
      createdAt: now,
      updatedAt: now,
    },
    {
      id: 5,
      recruitId: 104,
      createdBy: 2,
      title: "Read architecture docs",
      description: "Review docs/architecture.md and docs/api-spec.md.",
      category: "DOCUMENTATION",
      status: "TODO",
      dueDate: daysFromToday(5),
      completedAt: null,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: 6,
      recruitId: 105,
      createdBy: 1,
      title: "Ship starter project PR",
      description: "Deliver the first small feature PR.",
      category: "PROJECT",
      status: "TODO",
      dueDate: daysFromToday(7),
      completedAt: null,
      createdAt: now,
      updatedAt: now,
    },
  ];
  return raw.map((task) => ({
    ...task,
    recruitName: userName(task.recruitId),
    createdByName: userName(task.createdBy),
    overdue: computeOverdue(task),
  }));
}

let tasks = seedTasks();
let nextTaskId = tasks.length + 1;

/** Restores the seeded tasks between tests. */
export function resetTaskMocks(customTasks?: TaskResponse[]) {
  tasks = customTasks ? customTasks.map((task) => ({ ...task, overdue: computeOverdue(task) })) : seedTasks();
  nextTaskId = tasks.reduce((max, t) => Math.max(max, t.id), 0) + 1;
}

function caller(request: Request): MockDirectoryUser | undefined {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  if (!match) return undefined;
  const id = Number(match[1]);
  return (
    DIRECTORY.find((user) => user.id === id) ?? {
      id,
      email: `recruit-${id}@onboarding.local`,
      fullName: `Recruit #${id}`,
      role: "RECRUIT",
      managerId: null,
    }
  );
}

function inScopeRecruitIds(user: MockDirectoryUser): Set<number> | null {
  if (user.role === "ADMIN") return null;
  if (user.role === "RECRUIT") return new Set([user.id]);
  return new Set(DIRECTORY.filter((u) => u.role === "RECRUIT" && u.managerId === user.id).map((u) => u.id));
}

function isTaskInScope(user: MockDirectoryUser, task: TaskResponse) {
  const scoped = inScopeRecruitIds(user);
  return scoped === null || scoped.has(task.recruitId);
}

function canModifyTask(user: MockDirectoryUser, task: TaskResponse) {
  if (user.role === "ADMIN" || user.role === "MANAGER") return isTaskInScope(user, task);
  return task.recruitId === user.id && task.createdBy === user.id;
}

const unauthorized = () => problem(401, "Authentication is required.");

export const tasksHandlers = [
  http.get("*/api/v1/users", ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    if (user.role === "RECRUIT") return problem(403, "You do not have permission to list users.");

    const url = new URL(request.url);
    const roleFilter = url.searchParams.get("role");
    const scoped = inScopeRecruitIds(user);

    const items: RecruitOption[] = DIRECTORY.filter((entry) => {
      if (roleFilter && entry.role !== roleFilter) return false;
      if (scoped !== null && !scoped.has(entry.id)) return false;
      return true;
    }).map(({ id, fullName, email, managerId }) => ({ id, fullName, email, managerId }));

    return HttpResponse.json<PageResponse<RecruitOption>>({
      items,
      page: 0,
      size: 100,
      totalElements: items.length,
    });
  }),

  http.get("*/api/v1/tasks", ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();

    const url = new URL(request.url);
    const recruitIdParam = url.searchParams.get("recruitId");
    const statusParam = url.searchParams.get("status") as TaskStatus | null;
    const categoryParam = url.searchParams.get("category") as TaskCategory | null;
    const dueBeforeParam = url.searchParams.get("dueBefore");
    const overdueParam = url.searchParams.get("overdue");
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0);
    const size = Math.min(100, Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20));

    const filtered = tasks
      .map((task) => ({ ...task, overdue: computeOverdue(task) }))
      .filter((task) => isTaskInScope(user, task))
      .filter((task) => (!recruitIdParam ? true : task.recruitId === Number(recruitIdParam)))
      .filter((task) => (!statusParam ? true : task.status === statusParam))
      .filter((task) => (!categoryParam ? true : task.category === categoryParam))
      .filter((task) => (!dueBeforeParam ? true : Boolean(task.dueDate && task.dueDate < dueBeforeParam)))
      .filter((task) => (overdueParam === "true" ? Boolean(task.overdue) : true))
      .sort((a, b) => {
        if (a.dueDate && b.dueDate && a.dueDate !== b.dueDate) return a.dueDate.localeCompare(b.dueDate);
        if (a.dueDate && !b.dueDate) return -1;
        if (!a.dueDate && b.dueDate) return 1;
        return a.id - b.id;
      });

    const start = page * size;
    const items = filtered.slice(start, start + size);

    return HttpResponse.json<PageResponse<TaskResponse>>({
      items,
      page,
      size,
      totalElements: filtered.length,
    });
  }),

  http.get("*/api/v1/tasks/:id", ({ request, params }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const task = tasks.find((t) => t.id === Number(params.id));
    if (!task || !isTaskInScope(user, task)) return problem(404, "Task not found.");
    return HttpResponse.json<TaskResponse>({ ...task, overdue: computeOverdue(task) });
  }),

  http.post<never, CreateTaskRequest>("*/api/v1/tasks", async ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const body = await request.json();

    const title = body.title?.trim() ?? "";
    if (!title) return problem(400, "Validation failed.", [{ field: "title", message: "Title is required." }]);

    const targetRecruitId = user.role === "RECRUIT" ? user.id : body.recruitId;
    if (!targetRecruitId) {
      return problem(400, "Validation failed.", [{ field: "recruitId", message: "Recruit is required." }]);
    }

    const recruit =
      user.role === "RECRUIT" && targetRecruitId === user.id
        ? user
        : DIRECTORY.find((u) => u.id === targetRecruitId && u.role === "RECRUIT");
    const scoped = inScopeRecruitIds(user);
    if (!recruit || (scoped !== null && !scoped.has(recruit.id))) {
      return problem(404, "Recruit not found.");
    }

    const now = new Date().toISOString();
    const created: TaskResponse = {
      id: nextTaskId++,
      recruitId: recruit.id,
      recruitName: recruit.fullName,
      createdBy: user.id,
      createdByName: user.fullName,
      title,
      description: body.description?.trim() ? body.description.trim() : null,
      category: body.category,
      status: "TODO",
      dueDate: body.dueDate || null,
      completedAt: null,
      createdAt: now,
      updatedAt: now,
      overdue: false,
    };
    created.overdue = computeOverdue(created);
    tasks = [...tasks, created];
    return HttpResponse.json<TaskResponse>(created, { status: 201 });
  }),

  http.put<{ id: string }, UpdateTaskRequest>("*/api/v1/tasks/:id", async ({ request, params }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const index = tasks.findIndex((t) => t.id === Number(params.id));
    if (index === -1 || !isTaskInScope(user, tasks[index])) return problem(404, "Task not found.");
    if (!canModifyTask(user, tasks[index])) {
      return problem(403, "You can only edit tasks you created.");
    }

    const body = await request.json();
    const title = body.title?.trim() ?? "";
    if (!title) return problem(400, "Validation failed.", [{ field: "title", message: "Title is required." }]);

    const updated: TaskResponse = {
      ...tasks[index],
      title,
      description: body.description?.trim() ? body.description.trim() : null,
      category: body.category,
      dueDate: body.dueDate || null,
      updatedAt: new Date().toISOString(),
    };
    updated.overdue = computeOverdue(updated);
    tasks = tasks.map((t, i) => (i === index ? updated : t));
    return HttpResponse.json<TaskResponse>(updated);
  }),

  http.patch<{ id: string }, UpdateTaskStatusRequest>("*/api/v1/tasks/:id/status", async ({ request, params }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const index = tasks.findIndex((t) => t.id === Number(params.id));
    if (index === -1 || !isTaskInScope(user, tasks[index])) return problem(404, "Task not found.");

    const { status: nextStatus } = await request.json();
    const current = tasks[index];
    if (!ALLOWED_TRANSITIONS[current.status].includes(nextStatus)) {
      return problem(409, `Cannot transition task from ${current.status} to ${nextStatus}.`);
    }

    const now = new Date().toISOString();
    const updated: TaskResponse = {
      ...current,
      status: nextStatus,
      completedAt: nextStatus === "DONE" ? now : null,
      updatedAt: now,
    };
    updated.overdue = computeOverdue(updated);
    tasks = tasks.map((t, i) => (i === index ? updated : t));
    return HttpResponse.json<TaskResponse>(updated);
  }),

  http.delete<{ id: string }>("*/api/v1/tasks/:id", ({ request, params }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const task = tasks.find((t) => t.id === Number(params.id));
    if (!task || !isTaskInScope(user, task)) return problem(404, "Task not found.");
    if (!canModifyTask(user, task)) {
      return problem(403, "You can only delete tasks you created.");
    }
    tasks = tasks.filter((t) => t.id !== task.id);
    return new HttpResponse(null, { status: 204 });
  }),
];
