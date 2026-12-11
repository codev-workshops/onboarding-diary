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
  AnonymousFeedbackSummary,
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

type MockRecruit = RecruitProgressItem & { managerId: number; lastActivityDate: string };

const MOCK_RECRUITS: MockRecruit[] = [
  {
    recruitId: 3,
    managerId: 2,
    recruitName: "Riley Recruit",
    recruitEmail: "recruit@onboarding.local",
    tasksDone: 6,
    tasksTotal: 12,
    completionPercent: 50,
    overdueTasks: 1,
    openIssues: 2,
    lastActivityDate: "2026-02-10",
  },
  {
    recruitId: 4,
    managerId: 2,
    recruitName: "Sam Starter",
    recruitEmail: "sam@onboarding.local",
    tasksDone: 8,
    tasksTotal: 10,
    completionPercent: 80,
    overdueTasks: 1,
    openIssues: 1,
    lastActivityDate: "2026-03-15",
  },
  {
    recruitId: 5,
    managerId: 99,
    recruitName: "Taylor Trainee",
    recruitEmail: "taylor@onboarding.local",
    tasksDone: 7,
    tasksTotal: 10,
    completionPercent: 70,
    overdueTasks: 1,
    openIssues: 1,
    lastActivityDate: "2026-04-20",
  },
];

type MockTaskRecord = {
  recruitId: number;
  date: string;
  category: string;
  todo: number;
  inProgress: number;
  blocked: number;
  done: number;
};

const MOCK_TASK_RECORDS: MockTaskRecord[] = [
  { recruitId: 3, date: "2026-02-05", category: "ORIENTATION", todo: 1, inProgress: 0, blocked: 0, done: 3 },
  { recruitId: 3, date: "2026-02-10", category: "ACCESS_SETUP", todo: 1, inProgress: 1, blocked: 1, done: 1 },
  { recruitId: 3, date: "2026-02-18", category: "TRAINING", todo: 0, inProgress: 2, blocked: 0, done: 2 },
  { recruitId: 4, date: "2026-03-04", category: "ORIENTATION", todo: 0, inProgress: 1, blocked: 0, done: 2 },
  { recruitId: 4, date: "2026-03-10", category: "ACCESS_SETUP", todo: 0, inProgress: 1, blocked: 0, done: 3 },
  { recruitId: 4, date: "2026-03-15", category: "PROJECT", todo: 2, inProgress: 0, blocked: 0, done: 3 },
  { recruitId: 5, date: "2026-04-12", category: "TRAINING", todo: 2, inProgress: 0, blocked: 0, done: 4 },
  { recruitId: 5, date: "2026-04-20", category: "PROJECT", todo: 1, inProgress: 3, blocked: 1, done: 3 },
];

type MockIssueRecord = {
  recruitId: number;
  date: string;
  ageBucket: "0-2 days" | "3-7 days" | ">7 days";
  priority: "LOW" | "MEDIUM" | "HIGH";
};

const MOCK_ISSUE_RECORDS: MockIssueRecord[] = [
  { recruitId: 3, date: "2026-02-08", ageBucket: "0-2 days", priority: "LOW" },
  { recruitId: 3, date: "2026-02-10", ageBucket: "3-7 days", priority: "HIGH" },
  { recruitId: 4, date: "2026-03-12", ageBucket: "0-2 days", priority: "MEDIUM" },
  { recruitId: 4, date: "2026-03-15", ageBucket: ">7 days", priority: "HIGH" },
  { recruitId: 5, date: "2026-04-18", ageBucket: "3-7 days", priority: "MEDIUM" },
];

type MockFeedbackRecord = FeedbackSummaryRow & { date: string };

const MOCK_FEEDBACK_RECORDS: MockFeedbackRecord[] = [
  { recruitId: 3, recruitName: "Riley Recruit", feedbackCount: 3, averageRating: 4.3, date: "2026-02-10" },
  { recruitId: 4, recruitName: "Sam Starter", feedbackCount: 2, averageRating: 4.5, date: "2026-03-15" },
  { recruitId: 5, recruitName: "Taylor Trainee", feedbackCount: 1, averageRating: null, date: "2026-04-20" },
];

type MockAnonymousFeedbackRecord = {
  date: string;
  rating: number | null;
  body: string;
};

const MIN_ANONYMOUS_COHORT_SIZE = 3;

const MOCK_ANONYMOUS_FEEDBACK: MockAnonymousFeedbackRecord[] = [
  {
    date: "2026-02-12",
    rating: 4,
    body: "More pair-programming sessions in week one would help ramp up faster.",
  },
  {
    date: "2026-03-18",
    rating: 5,
    body: "Onboarding documentation was clear and easy to follow.",
  },
];

function buildAnonymousSummary(role: Role, from?: string, to?: string, recruitId?: number): AnonymousFeedbackSummary {
  if (recruitId !== undefined) {
    const allowedCount = visibleRecruitIds(role, recruitId).size;
    return {
      eligible: false,
      minCohortSize: MIN_ANONYMOUS_COHORT_SIZE,
      cohortSize: allowedCount,
      feedbackCount: null,
      ratedFeedbackCount: null,
      averageRating: null,
      comments: [],
    };
  }

  const cohortSize = scopedRecruits(role).length;
  if (cohortSize < MIN_ANONYMOUS_COHORT_SIZE) {
    return {
      eligible: false,
      minCohortSize: MIN_ANONYMOUS_COHORT_SIZE,
      cohortSize,
      feedbackCount: null,
      ratedFeedbackCount: null,
      averageRating: null,
      comments: [],
    };
  }

  const matching = MOCK_ANONYMOUS_FEEDBACK.filter((record) => inDateRange(record.date, from, to));
  const rated = matching.filter((record) => record.rating !== null);
  const averageRating =
    rated.length > 0
      ? Math.round((rated.reduce((sum, record) => sum + (record.rating ?? 0), 0) / rated.length) * 10) / 10
      : null;

  return {
    eligible: true,
    minCohortSize: MIN_ANONYMOUS_COHORT_SIZE,
    cohortSize,
    feedbackCount: matching.length,
    ratedFeedbackCount: rated.length,
    averageRating,
    comments: matching.map((record) => record.body),
  };
}

function scopedRecruits(role: Role): MockRecruit[] {
  return role === "ADMIN" ? MOCK_RECRUITS : MOCK_RECRUITS.filter((r) => r.managerId === 2);
}

function toRecruitProgressItem(recruit: MockRecruit): RecruitProgressItem {
  return {
    recruitId: recruit.recruitId,
    recruitName: recruit.recruitName,
    recruitEmail: recruit.recruitEmail,
    tasksDone: recruit.tasksDone,
    tasksTotal: recruit.tasksTotal,
    completionPercent: recruit.completionPercent,
    overdueTasks: recruit.overdueTasks,
    openIssues: recruit.openIssues,
  };
}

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

function parseFilters(url: URL) {
  const from = url.searchParams.get("from") || undefined;
  const to = url.searchParams.get("to") || undefined;
  const rawRecruitId = url.searchParams.get("recruitId");
  const parsed = rawRecruitId ? Number(rawRecruitId) : NaN;
  const recruitId = Number.isFinite(parsed) && parsed > 0 ? parsed : undefined;
  return { from, to, recruitId };
}

function inDateRange(date: string, from?: string, to?: string): boolean {
  if (from && date < from) return false;
  if (to && date > to) return false;
  return true;
}

function visibleRecruitIds(role: Role, recruitId?: number): Set<number> {
  const allowed = scopedRecruits(role).map((r) => r.recruitId);
  if (recruitId !== undefined) {
    return new Set(allowed.includes(recruitId) ? [recruitId] : []);
  }
  return new Set(allowed);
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
    return HttpResponse.json<DashboardRecruitsResponse>({
      items: scopedRecruits(role).map(toRecruitProgressItem),
    });
  }),

  http.get("*/api/v1/reports/recruit-progress", ({ request }) => {
    const role = callerRole(request);
    if (!role) return unauthorized();
    if (role === "RECRUIT") return forbidden();

    const { from, to, recruitId } = parseFilters(new URL(request.url));
    const allowedIds = visibleRecruitIds(role, recruitId);
    const items = scopedRecruits(role)
      .filter((r) => allowedIds.has(r.recruitId) && inDateRange(r.lastActivityDate, from, to))
      .map(toRecruitProgressItem);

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

    const { from, to, recruitId } = parseFilters(new URL(request.url));
    const allowedIds = visibleRecruitIds(role, recruitId);
    const byCategory = new Map<string, TaskReportRow>();

    for (const record of MOCK_TASK_RECORDS) {
      if (!allowedIds.has(record.recruitId) || !inDateRange(record.date, from, to)) continue;
      const existing = byCategory.get(record.category) ?? {
        category: record.category,
        todo: 0,
        inProgress: 0,
        blocked: 0,
        done: 0,
        total: 0,
      };
      existing.todo += record.todo;
      existing.inProgress += record.inProgress;
      existing.blocked += record.blocked;
      existing.done += record.done;
      existing.total += record.todo + record.inProgress + record.blocked + record.done;
      byCategory.set(record.category, existing);
    }

    const items = Array.from(byCategory.values());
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

    const { from, to, recruitId } = parseFilters(new URL(request.url));
    const allowedIds = visibleRecruitIds(role, recruitId);
    const buckets: Array<"0-2 days" | "3-7 days" | ">7 days"> = ["0-2 days", "3-7 days", ">7 days"];
    const byBucket = new Map<string, IssueAgingRow>();

    for (const record of MOCK_ISSUE_RECORDS) {
      if (!allowedIds.has(record.recruitId) || !inDateRange(record.date, from, to)) continue;
      const existing = byBucket.get(record.ageBucket) ?? {
        ageBucket: record.ageBucket,
        low: 0,
        medium: 0,
        high: 0,
        total: 0,
      };
      if (record.priority === "LOW") existing.low += 1;
      if (record.priority === "MEDIUM") existing.medium += 1;
      if (record.priority === "HIGH") existing.high += 1;
      existing.total += 1;
      byBucket.set(record.ageBucket, existing);
    }

    const items = buckets.map((bucket) => byBucket.get(bucket)).filter((row): row is IssueAgingRow => Boolean(row));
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

    const { from, to, recruitId } = parseFilters(new URL(request.url));
    const allowedIds = visibleRecruitIds(role, recruitId);
    const items: FeedbackSummaryRow[] = MOCK_FEEDBACK_RECORDS.filter(
      (r) => allowedIds.has(r.recruitId) && inDateRange(r.date, from, to),
    ).map(({ recruitId: id, recruitName, feedbackCount, averageRating }) => ({
      recruitId: id,
      recruitName,
      feedbackCount,
      averageRating,
    }));

    if (wantsCsv(request)) {
      return csvResponse(
        "feedback-report.csv",
        ["recruitId", "recruitName", "feedbackCount", "averageRating"],
        items.map((r) => [r.recruitId, r.recruitName, r.feedbackCount, r.averageRating]),
      );
    }
    return HttpResponse.json<FeedbackReport>({
      from: from ?? null,
      to: to ?? null,
      recruitId: recruitId ?? null,
      items,
      anonymousSummary: buildAnonymousSummary(role, from, to, recruitId),
    });
  }),
];
