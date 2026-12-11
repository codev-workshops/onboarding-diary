import createClient from "openapi-fetch";
import { authFetch } from "@/lib/api/client";
import { unwrap, type ProblemDetail } from "@/lib/api/errors";

export type RecruitDashboardSummary = {
  role: "RECRUIT";
  tasksTodo: number;
  tasksInProgress: number;
  tasksBlocked: number;
  tasksDone: number;
  tasksOverdue: number;
  openIssues: number;
  feedbackCount: number;
  notesCount: number;
};

export type ManagerDashboardSummary = {
  role: "MANAGER";
  recruitsCount: number;
  tasksTodo: number;
  tasksInProgress: number;
  tasksBlocked: number;
  tasksDone: number;
  tasksOverdue: number;
  openIssues: number;
};

export type AdminDashboardSummary = {
  role: "ADMIN";
  totalUsers: number;
  adminsCount: number;
  managersCount: number;
  recruitsCount: number;
  tasksTodo: number;
  tasksInProgress: number;
  tasksBlocked: number;
  tasksDone: number;
  tasksOverdue: number;
  openIssues: number;
};

export type DashboardSummary = RecruitDashboardSummary | ManagerDashboardSummary | AdminDashboardSummary;

export type RecruitProgressItem = {
  recruitId: number;
  recruitName: string;
  recruitEmail: string;
  tasksDone: number;
  tasksTotal: number;
  completionPercent: number;
  overdueTasks: number;
  openIssues: number;
};

export type DashboardRecruitsResponse = {
  items: RecruitProgressItem[];
};

type BackendTaskStatusCounts = {
  todo: number;
  inProgress: number;
  blocked: number;
  done: number;
  total: number;
};

type RawDashboardSummary =
  | DashboardSummary
  | {
      role: "RECRUIT" | "MANAGER" | "ADMIN";
      tasksByStatus: BackendTaskStatusCounts;
      overdueTasks: number;
      openIssues: number;
      feedbackCount: number;
      notesCount: number;
      activeRecruits?: number | null;
      activeManagers?: number | null;
    };

type RawRecruitProgressItem = {
  recruitId: number;
  recruitName?: string;
  fullName?: string;
  recruitEmail?: string;
  email?: string;
  tasksDone: number;
  tasksTotal: number;
  completionPercent: number;
  overdueTasks: number;
  openIssues: number;
};

type RawDashboardRecruitsResponse = {
  items: RawRecruitProgressItem[];
};

type DashboardPaths = {
  "/api/v1/dashboard/summary": {
    get: {
      responses: {
        200: { content: { "application/json": RawDashboardSummary } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/dashboard/recruits": {
    get: {
      responses: {
        200: { content: { "application/json": RawDashboardRecruitsResponse } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
};

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

const dashboardClient = createClient<DashboardPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

function normalizeDashboardSummary(raw: RawDashboardSummary): DashboardSummary {
  if (!("tasksByStatus" in raw)) return raw;

  const tasksTodo = raw.tasksByStatus.todo;
  const tasksInProgress = raw.tasksByStatus.inProgress;
  const tasksBlocked = raw.tasksByStatus.blocked;
  const tasksDone = raw.tasksByStatus.done;
  const tasksOverdue = raw.overdueTasks;
  const openIssues = raw.openIssues;

  if (raw.role === "RECRUIT") {
    return {
      role: "RECRUIT",
      tasksTodo,
      tasksInProgress,
      tasksBlocked,
      tasksDone,
      tasksOverdue,
      openIssues,
      feedbackCount: raw.feedbackCount,
      notesCount: raw.notesCount,
    };
  }

  if (raw.role === "MANAGER") {
    return {
      role: "MANAGER",
      recruitsCount: raw.activeRecruits ?? 0,
      tasksTodo,
      tasksInProgress,
      tasksBlocked,
      tasksDone,
      tasksOverdue,
      openIssues,
    };
  }

  const recruitsCount = raw.activeRecruits ?? 0;
  const managersCount = raw.activeManagers ?? 0;
  return {
    role: "ADMIN",
    totalUsers: recruitsCount + managersCount,
    adminsCount: 0,
    managersCount,
    recruitsCount,
    tasksTodo,
    tasksInProgress,
    tasksBlocked,
    tasksDone,
    tasksOverdue,
    openIssues,
  };
}

function normalizeRecruitProgressItem(raw: RawRecruitProgressItem): RecruitProgressItem {
  return {
    recruitId: raw.recruitId,
    recruitName: raw.recruitName ?? raw.fullName ?? "",
    recruitEmail: raw.recruitEmail ?? raw.email ?? "",
    tasksDone: raw.tasksDone,
    tasksTotal: raw.tasksTotal,
    completionPercent: raw.completionPercent,
    overdueTasks: raw.overdueTasks,
    openIssues: raw.openIssues,
  };
}

export async function fetchDashboardSummary(): Promise<DashboardSummary> {
  const raw = await unwrap(dashboardClient.GET("/api/v1/dashboard/summary"));
  return normalizeDashboardSummary(raw);
}

export async function fetchDashboardRecruits(): Promise<DashboardRecruitsResponse> {
  const raw = await unwrap(dashboardClient.GET("/api/v1/dashboard/recruits"));
  return { items: raw.items.map(normalizeRecruitProgressItem) };
}
