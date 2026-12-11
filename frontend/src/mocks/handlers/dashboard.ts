import { http, HttpResponse } from "msw";
import type {
  AdminDashboardSummary,
  DashboardRecruitsResponse,
  DashboardSummary,
  ManagerDashboardSummary,
  RecruitDashboardSummary,
  RecruitProgressItem,
} from "@/features/dashboard/api";
import type {
  FeedbackReport,
  FeedbackSummaryRow,
  IssueAgingRow,
  IssuesReport,
  RecruitProgressReport,
  TaskReportRow,
  TasksReport,
} from "@/features/reports/api";
import { problem } from "./problem";

type Role = "ADMIN" | "MANAGER" | "RECRUIT";

const MOCK_USER_ROLES: Record<number, Role> = {
  1: "ADMIN",
  2: "MANAGER",
  3: "RECRUIT",
};

function callerRole(request: Request): Role | undefined {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  if (!match) return undefined;
  return MOCK_USER_ROLES[Number(match[1])] ?? "RECRUIT";
}

const unauthorized = () => problem(401, "Authentication is required.");
const forbidden = () => problem(403, "You do not have permission to access this resource.");

const RECRUIT_SUMMARY: RecruitDashboardSummary = {
  role: "RECRUIT",
  tasksTodo: 2,
  tasksInProgress: 3,
  tasksBlocked: 1,
  tasksDone: 6,
  tasksOverdue: 1,
  openIssues: 2,
  feedbackCount: 3,
  notesCount: 5,
};

const MANAGER_SUMMARY: ManagerDashboardSummary = {
  role: "MANAGER",
  recruitsCount: 2,
  tasksTodo: 4,
  tasksInProgress: 5,
  tasksBlocked: 1,
  tasksDone: 14,
  tasksOverdue: 2,
  openIssues: 3,
};

const ADMIN_SUMMARY: AdminDashboardSummary = {
  role: "ADMIN",
  totalUsers: 6,
  adminsCount: 1,
  managersCount: 2,
  recruitsCount: 3,
  tasksTodo: 7,
  tasksInProgress: 8,
  tasksBlocked: 2,
  tasksDone: 21,
  tasksOverdue: 3,
  openIssues: 4,
};

const TEAM_RECRUITS: RecruitProgressItem[] = [
  {
    recruitId: 3,
    recruitName: "Riley Recruit",
    recruitEmail: "recruit@onboarding.local",
    tasksDone: 6,
    tasksTotal: 12,
    completionPercent: 50,
    overdueTasks: 1,
    openIssues: 2,
  },
  {
    recruitId: 4,
    recruitName: "Sam Starter",
    recruitEmail: "sam@onboarding.local",
    tasksDone: 8,
    tasksTotal: 10,
    completionPercent: 80,
    overdueTasks: 1,
    openIssues: 1,
  },
];

const ALL_RECRUITS: RecruitProgressItem[] = [
  ...TEAM_RECRUITS,
  {
    recruitId: 5,
    recruitName: "Taylor Trainee",
    recruitEmail: "taylor@onboarding.local",
    tasksDone: 7,
    tasksTotal: 10,
    completionPercent: 70,
    overdueTasks: 1,
    openIssues: 1,
  },
];

const TASK_ROWS: TaskReportRow[] = [
  { category: "ORIENTATION", todo: 1, inProgress: 1, blocked: 0, done: 5, total: 7 },
  { category: "ACCESS_SETUP", todo: 1, inProgress: 2, blocked: 1, done: 4, total: 8 },
  { category: "TRAINING", todo: 2, inProgress: 2, blocked: 0, done: 6, total: 10 },
  { category: "PROJECT", todo: 3, inProgress: 3, blocked: 1, done: 6, total: 13 },
];

const ISSUE_AGING_ROWS: IssueAgingRow[] = [
  { ageBucket: "0-2 days", low: 1, medium: 1, high: 0, total: 2 },
  { ageBucket: "3-7 days", low: 0, medium: 1, high: 1, total: 2 },
  { ageBucket: ">7 days", low: 0, medium: 0, high: 1, total: 1 },
];

const FEEDBACK_ROWS: FeedbackSummaryRow[] = [
  { recruitId: 3, recruitName: "Riley Recruit", feedbackCount: 3, averageRating: 4.3 },
  { recruitId: 4, recruitName: "Sam Starter", feedbackCount: 2, averageRating: 4.5 },
  { recruitId: 5, recruitName: "Taylor Trainee", feedbackCount: 1, averageRating: null },
];

function wantsCsv(request: Request): boolean {
  return (request.headers.get("Accept") ?? "").includes("text/csv");
}

function csvResponse(filename: string, headers: string[], rows: Array<Array<string | number | null>>) {
  const escapeCell = (value: string | number | null) => {
    const text = value === null ? "" : String(value);
    return /[",\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
  };
  const body = [headers.join(","), ...rows.map((row) => row.map(escapeCell).join(","))].join("\n");
  return new HttpResponse(body, {
    status: 200,
    headers: {
      "Content-Type": "text/csv; charset=utf-8",
      "Content-Disposition": `attachment; filename="${filename}"`,
    },
  });
}

function parseRecruitId(url: URL): number | undefined {
  const raw = url.searchParams.get("recruitId");
  if (!raw) return undefined;
  const parsed = Number(raw);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined;
}

function isFutureRange(url: URL): boolean {
  const from = url.searchParams.get("from");
  return Boolean(from && from > "2090-01-01");
}

export const dashboardHandlers = [
  http.get("*/api/v1/dashboard/summary", ({ request }) => {
    const role = callerRole(request);
    if (!role) return unauthorized();
    const summary: DashboardSummary =
      role === "ADMIN" ? ADMIN_SUMMARY : role === "MANAGER" ? MANAGER_SUMMARY : RECRUIT_SUMMARY;
    return HttpResponse.json<DashboardSummary>(summary);
  }),

  http.get("*/api/v1/dashboard/recruits", ({ request }) => {
    const role = callerRole(request);
    if (!role) return unauthorized();
    if (role === "RECRUIT") return forbidden();
    const items = role === "ADMIN" ? ALL_RECRUITS : TEAM_RECRUITS;
    return HttpResponse.json<DashboardRecruitsResponse>({ items });
  }),

  http.get("*/api/v1/reports/recruit-progress", ({ request }) => {
    const role = callerRole(request);
    if (!role) return unauthorized();
    if (role === "RECRUIT") return forbidden();

    const url = new URL(request.url);
    const recruitId = parseRecruitId(url);
    const base = role === "ADMIN" ? ALL_RECRUITS : TEAM_RECRUITS;
    const items = isFutureRange(url)
      ? []
      : recruitId !== undefined
        ? base.filter((row) => row.recruitId === recruitId)
        : base;

    if (wantsCsv(request)) {
      return csvResponse(
        "recruit-progress-report.csv",
        [
          "recruitId",
          "recruitName",
          "recruitEmail",
          "tasksDone",
          "tasksTotal",
          "completionPercent",
          "overdueTasks",
          "openIssues",
        ],
        items.map((r) => [
          r.recruitId,
          r.recruitName,
          r.recruitEmail,
          r.tasksDone,
          r.tasksTotal,
          r.completionPercent,
          r.overdueTasks,
          r.openIssues,
        ]),
      );
    }
    return HttpResponse.json<RecruitProgressReport>({ items });
  }),

  http.get("*/api/v1/reports/tasks", ({ request }) => {
    const role = callerRole(request);
    if (!role) return unauthorized();
    if (role === "RECRUIT") return forbidden();

    const url = new URL(request.url);
    const recruitId = parseRecruitId(url);
    const items = isFutureRange(url)
      ? []
      : recruitId !== undefined
        ? TASK_ROWS.slice(0, 2).map((row) => ({
            ...row,
            todo: Math.max(0, Math.floor(row.todo / 2)),
            inProgress: Math.max(0, Math.floor(row.inProgress / 2)),
            done: Math.max(1, Math.floor(row.done / 2)),
            total:
              Math.max(0, Math.floor(row.todo / 2)) +
              Math.max(0, Math.floor(row.inProgress / 2)) +
              row.blocked +
              Math.max(1, Math.floor(row.done / 2)),
          }))
        : TASK_ROWS;

    if (wantsCsv(request)) {
      return csvResponse(
        "tasks-report.csv",
        ["category", "todo", "inProgress", "blocked", "done", "total"],
        items.map((r) => [r.category, r.todo, r.inProgress, r.blocked, r.done, r.total]),
      );
    }
    return HttpResponse.json<TasksReport>({ items });
  }),

  http.get("*/api/v1/reports/issues", ({ request }) => {
    const role = callerRole(request);
    if (!role) return unauthorized();
    if (role === "RECRUIT") return forbidden();

    const url = new URL(request.url);
    const recruitId = parseRecruitId(url);
    const items = isFutureRange(url) ? [] : recruitId !== undefined ? ISSUE_AGING_ROWS.slice(0, 2) : ISSUE_AGING_ROWS;

    if (wantsCsv(request)) {
      return csvResponse(
        "issues-report.csv",
        ["ageBucket", "low", "medium", "high", "total"],
        items.map((r) => [r.ageBucket, r.low, r.medium, r.high, r.total]),
      );
    }
    return HttpResponse.json<IssuesReport>({ items });
  }),

  http.get("*/api/v1/reports/feedback", ({ request }) => {
    const role = callerRole(request);
    if (!role) return unauthorized();
    if (role === "RECRUIT") return forbidden();

    const url = new URL(request.url);
    const recruitId = parseRecruitId(url);
    const scoped = role === "ADMIN" ? FEEDBACK_ROWS : FEEDBACK_ROWS.filter((r) => r.recruitId !== 5);
    const items = isFutureRange(url)
      ? []
      : recruitId !== undefined
        ? scoped.filter((r) => r.recruitId === recruitId)
        : scoped;

    if (wantsCsv(request)) {
      return csvResponse(
        "feedback-report.csv",
        ["recruitId", "recruitName", "feedbackCount", "averageRating"],
        items.map((r) => [r.recruitId, r.recruitName, r.feedbackCount, r.averageRating]),
      );
    }
    return HttpResponse.json<FeedbackReport>({ items });
  }),
];
