import createClient from "openapi-fetch";
import { authFetch } from "@/lib/api/client";
import { ApiError, unwrap, type ProblemDetail } from "@/lib/api/errors";

export type ReportTabId = "recruit-progress" | "tasks" | "issues" | "feedback";

export type ReportFilters = {
  from?: string;
  to?: string;
  recruitId?: number;
};

export type RecruitProgressRow = {
  recruitId: number;
  recruitName: string;
  recruitEmail: string;
  tasksDone: number;
  tasksTotal: number;
  completionPercent: number;
  overdueTasks: number;
  openIssues: number;
};

export type RecruitProgressReport = {
  items: RecruitProgressRow[];
};

export type TaskCategory =
  "ORIENTATION" | "TRAINING" | "ACCESS_SETUP" | "DOCUMENTATION" | "MEETING" | "PROJECT" | "OTHER";

export type TaskReportRow = {
  category: TaskCategory | string;
  todo: number;
  inProgress: number;
  blocked: number;
  done: number;
  total: number;
};

export type TasksReport = {
  items: TaskReportRow[];
};

export type IssueAgingRow = {
  ageBucket: "0-2 days" | "3-7 days" | ">7 days" | string;
  low: number;
  medium: number;
  high: number;
  total: number;
};

export type IssuesReport = {
  items: IssueAgingRow[];
};

export type FeedbackSummaryRow = {
  recruitId: number;
  recruitName: string;
  feedbackCount: number;
  averageRating: number | null;
};

export type FeedbackReport = {
  items: FeedbackSummaryRow[];
};

type ReportQueryParams = {
  from?: string;
  to?: string;
  recruitId?: number;
};

type ReportsPaths = {
  "/api/v1/reports/recruit-progress": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: { content: { "application/json": RecruitProgressReport } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/reports/tasks": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: { content: { "application/json": TasksReport } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/reports/issues": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: { content: { "application/json": IssuesReport } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/reports/feedback": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: { content: { "application/json": FeedbackReport } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
};

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

const reportsClient = createClient<ReportsPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

function toQuery(filters: ReportFilters): ReportQueryParams | undefined {
  const query: ReportQueryParams = {};
  if (filters.from) query.from = filters.from;
  if (filters.to) query.to = filters.to;
  if (filters.recruitId !== undefined) query.recruitId = filters.recruitId;
  return Object.keys(query).length > 0 ? query : undefined;
}

export function fetchRecruitProgressReport(filters: ReportFilters): Promise<RecruitProgressReport> {
  return unwrap(reportsClient.GET("/api/v1/reports/recruit-progress", { params: { query: toQuery(filters) } }));
}

export function fetchTasksReport(filters: ReportFilters): Promise<TasksReport> {
  return unwrap(reportsClient.GET("/api/v1/reports/tasks", { params: { query: toQuery(filters) } }));
}

export function fetchIssuesReport(filters: ReportFilters): Promise<IssuesReport> {
  return unwrap(reportsClient.GET("/api/v1/reports/issues", { params: { query: toQuery(filters) } }));
}

export function fetchFeedbackReport(filters: ReportFilters): Promise<FeedbackReport> {
  return unwrap(reportsClient.GET("/api/v1/reports/feedback", { params: { query: toQuery(filters) } }));
}

function parseFilename(disposition: string | null, fallback: string): string {
  if (!disposition) return fallback;
  const match = /filename="?([^";\n]+)"?/i.exec(disposition);
  return match?.[1] ? match[1] : fallback;
}

export async function downloadReportCsv(report: ReportTabId, filters: ReportFilters): Promise<string> {
  const url = new URL(`/api/v1/reports/${report}`, baseUrl);
  if (filters.from) url.searchParams.set("from", filters.from);
  if (filters.to) url.searchParams.set("to", filters.to);
  if (filters.recruitId !== undefined) url.searchParams.set("recruitId", String(filters.recruitId));

  const response = await authFetch(
    new Request(url.toString(), {
      method: "GET",
      headers: { Accept: "text/csv" },
    }),
  );

  if (!response.ok) {
    let detail: ProblemDetail | undefined;
    try {
      const parsed = (await response.json()) as ProblemDetail;
      if (parsed && typeof parsed === "object") detail = parsed;
    } catch {
      // Response body may not be JSON.
    }
    throw new ApiError(response.status, detail);
  }

  const csvText = await response.text();
  const filename = parseFilename(response.headers.get("Content-Disposition"), `${report}-report.csv`);
  const blob = new Blob([csvText], { type: "text/csv;charset=utf-8;" });
  const objectUrl = URL.createObjectURL(blob);
  try {
    const link = document.createElement("a");
    link.href = objectUrl;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
  } finally {
    URL.revokeObjectURL(objectUrl);
  }
  return filename;
}
