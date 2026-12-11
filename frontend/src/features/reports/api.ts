import createClient from "openapi-fetch";
import type { AnonymousFeedbackSummary } from "@/features/feedback/api";
import { authFetch } from "@/lib/api/client";
import { ApiError, unwrap, type ProblemDetail } from "@/lib/api/errors";

export type { AnonymousFeedbackSummary };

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
  from?: string | null;
  to?: string | null;
  recruitId?: number | null;
  items: FeedbackSummaryRow[];
  anonymousSummary?: AnonymousFeedbackSummary | null;
};

type ReportQueryParams = {
  from?: string;
  to?: string;
  recruitId?: number;
};

type RawRecruitProgressRow = {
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

type RawTaskReportItem =
  | TaskReportRow
  | {
      category: TaskCategory | string;
      status: string;
      count: number;
    };

type RawIssueAgingItem =
  | IssueAgingRow
  | {
      ageBucket: string;
      priority: string;
      count: number;
    };

type RawFeedbackSummaryRow = {
  recruitId: number;
  recruitName?: string;
  fullName?: string;
  feedbackCount: number;
  averageRating: number | null;
};

type ReportsPaths = {
  "/api/v1/reports/recruit-progress": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: { content: { "application/json": { items: RawRecruitProgressRow[] } } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/reports/tasks": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: { content: { "application/json": { items: RawTaskReportItem[] } } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/reports/issues": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: { content: { "application/json": { items: RawIssueAgingItem[] } } };
        default: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/reports/feedback": {
    get: {
      parameters: { query?: ReportQueryParams };
      responses: {
        200: {
          content: {
            "application/json": {
              from?: string | null;
              to?: string | null;
              recruitId?: number | null;
              items: RawFeedbackSummaryRow[];
              anonymousSummary?: AnonymousFeedbackSummary | null;
            };
          };
        };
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

function normalizeRecruitProgressRow(raw: RawRecruitProgressRow): RecruitProgressRow {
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

function normalizeTaskReportItems(items: RawTaskReportItem[]): TaskReportRow[] {
  const grouped = new Map<string, TaskReportRow>();
  for (const item of items) {
    if ("status" in item && "count" in item) {
      const existing = grouped.get(item.category) ?? {
        category: item.category,
        todo: 0,
        inProgress: 0,
        blocked: 0,
        done: 0,
        total: 0,
      };
      if (item.status === "TODO") existing.todo += item.count;
      else if (item.status === "IN_PROGRESS") existing.inProgress += item.count;
      else if (item.status === "BLOCKED") existing.blocked += item.count;
      else if (item.status === "DONE") existing.done += item.count;
      existing.total += item.count;
      grouped.set(item.category, existing);
    } else {
      grouped.set(item.category, item);
    }
  }
  return Array.from(grouped.values());
}

function normalizeIssueAgingItems(items: RawIssueAgingItem[]): IssueAgingRow[] {
  const grouped = new Map<string, IssueAgingRow>();
  for (const item of items) {
    if ("priority" in item && "count" in item) {
      const existing = grouped.get(item.ageBucket) ?? {
        ageBucket: item.ageBucket,
        low: 0,
        medium: 0,
        high: 0,
        total: 0,
      };
      if (item.priority === "LOW") existing.low += item.count;
      else if (item.priority === "MEDIUM") existing.medium += item.count;
      else if (item.priority === "HIGH") existing.high += item.count;
      existing.total += item.count;
      grouped.set(item.ageBucket, existing);
    } else {
      grouped.set(item.ageBucket, item);
    }
  }
  return Array.from(grouped.values());
}

function normalizeFeedbackRow(raw: RawFeedbackSummaryRow): FeedbackSummaryRow {
  return {
    recruitId: raw.recruitId,
    recruitName: raw.recruitName ?? raw.fullName ?? "",
    feedbackCount: raw.feedbackCount,
    averageRating: raw.averageRating ?? null,
  };
}

export async function fetchRecruitProgressReport(filters: ReportFilters): Promise<RecruitProgressReport> {
  const raw = await unwrap(
    reportsClient.GET("/api/v1/reports/recruit-progress", { params: { query: toQuery(filters) } }),
  );
  return { items: raw.items.map(normalizeRecruitProgressRow) };
}

export async function fetchTasksReport(filters: ReportFilters): Promise<TasksReport> {
  const raw = await unwrap(reportsClient.GET("/api/v1/reports/tasks", { params: { query: toQuery(filters) } }));
  return { items: normalizeTaskReportItems(raw.items) };
}

export async function fetchIssuesReport(filters: ReportFilters): Promise<IssuesReport> {
  const raw = await unwrap(reportsClient.GET("/api/v1/reports/issues", { params: { query: toQuery(filters) } }));
  return { items: normalizeIssueAgingItems(raw.items) };
}

export async function fetchFeedbackReport(filters: ReportFilters): Promise<FeedbackReport> {
  const raw = await unwrap(reportsClient.GET("/api/v1/reports/feedback", { params: { query: toQuery(filters) } }));
  return {
    from: raw.from ?? null,
    to: raw.to ?? null,
    recruitId: raw.recruitId ?? null,
    items: raw.items.map(normalizeFeedbackRow),
    anonymousSummary: raw.anonymousSummary ?? null,
  };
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
