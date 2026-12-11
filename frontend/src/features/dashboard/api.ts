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

type DashboardPaths = {
  "/api/v1/dashboard/summary": {
    get: {
      responses: {
        200: { content: { "application/json": DashboardSummary } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/dashboard/recruits": {
    get: {
      responses: {
        200: { content: { "application/json": DashboardRecruitsResponse } };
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

export function fetchDashboardSummary(): Promise<DashboardSummary> {
  return unwrap(dashboardClient.GET("/api/v1/dashboard/summary"));
}

export function fetchDashboardRecruits(): Promise<DashboardRecruitsResponse> {
  return unwrap(dashboardClient.GET("/api/v1/dashboard/recruits"));
}
