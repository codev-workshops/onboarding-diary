import { http, HttpResponse } from "msw";
import type {
  CommentPayload,
  Issue,
  IssueComment,
  IssuePayload,
  IssuePriority,
  IssueStatus,
  IssueStatusPayload,
  PageResponse,
} from "@/features/issues/api";
import type { UserProfile } from "@/features/auth/AuthContext";
import { problem } from "./problem";

type MockCaller = Pick<UserProfile, "id" | "fullName" | "role" | "managerId" | "managerName">;

const SEEDED_CALLERS: Record<number, MockCaller> = {
  1: { id: 1, fullName: "Ada Admin", role: "ADMIN", managerId: null, managerName: null },
  2: { id: 2, fullName: "Morgan Manager", role: "MANAGER", managerId: null, managerName: null },
  3: { id: 3, fullName: "Riley Recruit", role: "RECRUIT", managerId: 2, managerName: "Morgan Manager" },
};

const VALID_PRIORITIES = new Set<IssuePriority>(["LOW", "MEDIUM", "HIGH"]);
const VALID_STATUSES = new Set<IssueStatus>(["OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"]);

function seedIssues(): Issue[] {
  return [
    {
      id: 101,
      reporterId: 3,
      reporterName: "Riley Recruit",
      assigneeId: 2,
      assigneeName: "Morgan Manager",
      taskId: 12,
      title: "VPN access not provisioned",
      description: "Cannot connect to the staging VPN with my new corporate laptop credentials.",
      priority: "HIGH",
      status: "OPEN",
      resolvedAt: null,
      createdAt: "2026-01-10T09:00:00Z",
      updatedAt: "2026-01-10T09:00:00Z",
    },
    {
      id: 102,
      reporterId: 3,
      reporterName: "Riley Recruit",
      assigneeId: 2,
      assigneeName: "Morgan Manager",
      taskId: null,
      title: "Missing GitHub team permissions",
      description: "Need read/write access to the onboarding-diary repository before sprint kickoff.",
      priority: "MEDIUM",
      status: "IN_PROGRESS",
      resolvedAt: null,
      createdAt: "2026-01-11T10:30:00Z",
      updatedAt: "2026-01-11T14:00:00Z",
    },
    {
      id: 103,
      reporterId: 3,
      reporterName: "Riley Recruit",
      assigneeId: 2,
      assigneeName: "Morgan Manager",
      taskId: 15,
      title: "Local database seed script fails",
      description: "Running the initial Flyway migration throws a checksum error on H2.",
      priority: "HIGH",
      status: "RESOLVED",
      resolvedAt: "2026-01-12T16:00:00Z",
      createdAt: "2026-01-12T08:15:00Z",
      updatedAt: "2026-01-12T16:00:00Z",
    },
    {
      id: 104,
      reporterId: 3,
      reporterName: "Riley Recruit",
      assigneeId: 2,
      assigneeName: "Morgan Manager",
      taskId: null,
      title: "Badge pickup location unclear",
      description: "The orientation handbook lists two different reception desks for building B.",
      priority: "LOW",
      status: "CLOSED",
      resolvedAt: "2026-01-08T15:00:00Z",
      createdAt: "2026-01-08T11:00:00Z",
      updatedAt: "2026-01-09T09:00:00Z",
    },
  ];
}

function seedComments(): IssueComment[] {
  return [
    {
      id: 201,
      issueId: 101,
      authorId: 3,
      authorName: "Riley Recruit",
      authorRole: "RECRUIT",
      body: "Attached the error screenshot in IT ticket #4412.",
      createdAt: "2026-01-10T09:15:00Z",
      updatedAt: "2026-01-10T09:15:00Z",
    },
    {
      id: 202,
      issueId: 101,
      authorId: 2,
      authorName: "Morgan Manager",
      authorRole: "MANAGER",
      body: "Escalated this to IT Ops; they expect to enable your profile today.",
      createdAt: "2026-01-10T11:00:00Z",
      updatedAt: "2026-01-10T11:00:00Z",
    },
    {
      id: 203,
      issueId: 103,
      authorId: 2,
      authorName: "Morgan Manager",
      authorRole: "MANAGER",
      body: "Fixed in the latest bootstrap commit — please pull and verify.",
      createdAt: "2026-01-12T15:55:00Z",
      updatedAt: "2026-01-12T15:55:00Z",
    },
  ];
}

let issues = seedIssues();
let comments = seedComments();
let nextIssueId = 105;
let nextCommentId = 204;

/** Restores seeded issues and comments (call between tests). */
export function resetIssuesMocks(customIssues?: Issue[], customComments?: IssueComment[]) {
  issues = customIssues ? customIssues.map((item) => ({ ...item })) : seedIssues();
  comments = customComments ? customComments.map((item) => ({ ...item })) : seedComments();
  nextIssueId = Math.max(100, ...issues.map((i) => i.id)) + 1;
  nextCommentId = Math.max(200, ...comments.map((c) => c.id)) + 1;
}

function getCaller(request: Request): MockCaller | undefined {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  if (!match) return undefined;
  const id = Number(match[1]);
  return (
    SEEDED_CALLERS[id] ?? {
      id,
      fullName: `Recruit ${id}`,
      role: "RECRUIT",
      managerId: null,
      managerName: null,
    }
  );
}

function canViewIssue(caller: MockCaller, issue: Issue) {
  if (caller.role === "ADMIN") return true;
  if (caller.role === "MANAGER") return issue.reporterId === caller.id || issue.assigneeId === caller.id;
  return issue.reporterId === caller.id;
}

function validateIssuePayload(body: IssuePayload) {
  const errors: { field: string; message: string }[] = [];
  if (!body.title?.trim()) errors.push({ field: "title", message: "Title is required." });
  else if (body.title.trim().length > 200)
    errors.push({ field: "title", message: "Title must be at most 200 characters." });

  if (!body.description?.trim()) errors.push({ field: "description", message: "Description is required." });
  else if (body.description.trim().length > 4000)
    errors.push({ field: "description", message: "Description must be at most 4000 characters." });

  if (!VALID_PRIORITIES.has(body.priority)) errors.push({ field: "priority", message: "Invalid priority." });
  return errors;
}

const unauthorized = () => problem(401, "Authentication is required.");
const notFound = () => problem(404, "Issue not found.");
const noContent = () => new HttpResponse(null, { status: 204 });

export const issuesHandlers = [
  http.get("*/api/v1/issues", ({ request }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const url = new URL(request.url);
    const status = url.searchParams.get("status");
    const priority = url.searchParams.get("priority");
    const reporterId = url.searchParams.get("reporterId");
    const page = Math.max(0, Number(url.searchParams.get("page") ?? 0) || 0);
    const size = Math.min(100, Math.max(1, Number(url.searchParams.get("size") ?? 20) || 20));

    let filtered = issues.filter((issue) => canViewIssue(caller, issue));
    if (status) filtered = filtered.filter((issue) => issue.status === status);
    if (priority) filtered = filtered.filter((issue) => issue.priority === priority);
    if (reporterId) filtered = filtered.filter((issue) => issue.reporterId === Number(reporterId));

    filtered = [...filtered].sort((a, b) => b.createdAt.localeCompare(a.createdAt));

    const start = page * size;
    const items = filtered.slice(start, start + size);

    return HttpResponse.json<PageResponse<Issue>>({
      items,
      page,
      size,
      totalElements: filtered.length,
    });
  }),

  http.post<never, IssuePayload>("*/api/v1/issues", async ({ request }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();
    if (caller.role !== "RECRUIT") return problem(403, "Only recruits can raise new issues.");

    const body = await request.json();
    const errors = validateIssuePayload(body);
    if (errors.length > 0) return problem(400, "Validation failed.", errors);

    const now = new Date().toISOString();
    const created: Issue = {
      id: nextIssueId++,
      reporterId: caller.id,
      reporterName: caller.fullName,
      assigneeId: caller.managerId ?? null,
      assigneeName: caller.managerName ?? null,
      taskId: body.taskId ?? null,
      title: body.title.trim(),
      description: body.description.trim(),
      priority: body.priority,
      status: "OPEN",
      resolvedAt: null,
      createdAt: now,
      updatedAt: now,
    };
    issues.unshift(created);
    return HttpResponse.json<Issue>(created, { status: 201 });
  }),

  http.get<{ id: string }>("*/api/v1/issues/:id", ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const issue = issues.find((item) => item.id === Number(params.id));
    if (!issue || !canViewIssue(caller, issue)) return notFound();
    return HttpResponse.json<Issue>(issue);
  }),

  http.put<{ id: string }, IssuePayload>("*/api/v1/issues/:id", async ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();
    if (caller.role === "MANAGER") return problem(403, "Managers cannot edit issue details.");

    const issue = issues.find((item) => item.id === Number(params.id));
    if (!issue || !canViewIssue(caller, issue)) return notFound();

    if (caller.role === "RECRUIT" && issue.status !== "OPEN") {
      return problem(409, "Recruits can only edit issues while they are OPEN.");
    }

    const body = await request.json();
    const errors = validateIssuePayload(body);
    if (errors.length > 0) return problem(400, "Validation failed.", errors);

    const updated: Issue = {
      ...issue,
      title: body.title.trim(),
      description: body.description.trim(),
      priority: body.priority,
      taskId: body.taskId ?? null,
      updatedAt: new Date().toISOString(),
    };
    issues = issues.map((item) => (item.id === updated.id ? updated : item));
    return HttpResponse.json<Issue>(updated);
  }),

  http.patch<{ id: string }, IssueStatusPayload>("*/api/v1/issues/:id/status", async ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const issue = issues.find((item) => item.id === Number(params.id));
    if (!issue || !canViewIssue(caller, issue)) return notFound();

    const { status } = await request.json();
    if (!VALID_STATUSES.has(status)) {
      return problem(400, "Invalid issue status.", [{ field: "status", message: "Invalid issue status." }]);
    }

    if (caller.role === "RECRUIT") {
      const allowed = issue.status === "RESOLVED" && (status === "CLOSED" || status === "OPEN");
      if (!allowed) {
        return problem(409, "Recruits may only close or reopen resolved issues.");
      }
    }

    const now = new Date().toISOString();
    const resolvedAt =
      status === "RESOLVED" ? now : status === "OPEN" || status === "IN_PROGRESS" ? null : issue.resolvedAt;
    const updated: Issue = { ...issue, status, resolvedAt, updatedAt: now };
    issues = issues.map((item) => (item.id === updated.id ? updated : item));
    return HttpResponse.json<Issue>(updated);
  }),

  http.delete<{ id: string }>("*/api/v1/issues/:id", ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();
    if (caller.role !== "ADMIN") return problem(403, "Only admins can delete issues.");

    const id = Number(params.id);
    if (!issues.some((item) => item.id === id)) return notFound();
    issues = issues.filter((item) => item.id !== id);
    comments = comments.filter((comment) => comment.issueId !== id);
    return noContent();
  }),

  http.get<{ id: string }>("*/api/v1/issues/:id/comments", ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const issue = issues.find((item) => item.id === Number(params.id));
    if (!issue || !canViewIssue(caller, issue)) return notFound();

    const thread = comments
      .filter((comment) => comment.issueId === issue.id)
      .sort((a, b) => a.createdAt.localeCompare(b.createdAt));
    return HttpResponse.json<IssueComment[]>(thread);
  }),

  http.post<{ id: string }, CommentPayload>("*/api/v1/issues/:id/comments", async ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const issue = issues.find((item) => item.id === Number(params.id));
    if (!issue || !canViewIssue(caller, issue)) return notFound();

    const { body } = await request.json();
    if (!body?.trim()) {
      return problem(400, "Validation failed.", [{ field: "body", message: "Comment cannot be empty." }]);
    }

    const now = new Date().toISOString();
    const created: IssueComment = {
      id: nextCommentId++,
      issueId: issue.id,
      authorId: caller.id,
      authorName: caller.fullName,
      authorRole: caller.role,
      body: body.trim(),
      createdAt: now,
      updatedAt: now,
    };
    comments.push(created);
    return HttpResponse.json<IssueComment>(created, { status: 201 });
  }),

  http.put<{ id: string; commentId: string }, CommentPayload>(
    "*/api/v1/issues/:id/comments/:commentId",
    async ({ request, params }) => {
      const caller = getCaller(request);
      if (!caller) return unauthorized();

      const issue = issues.find((item) => item.id === Number(params.id));
      if (!issue || !canViewIssue(caller, issue)) return notFound();

      const comment = comments.find((item) => item.id === Number(params.commentId) && item.issueId === issue.id);
      if (!comment) return problem(404, "Comment not found.");
      if (comment.authorId !== caller.id) return problem(403, "Only the comment author can edit this comment.");

      const { body } = await request.json();
      if (!body?.trim()) {
        return problem(400, "Validation failed.", [{ field: "body", message: "Comment cannot be empty." }]);
      }

      const updated: IssueComment = { ...comment, body: body.trim(), updatedAt: new Date().toISOString() };
      comments = comments.map((item) => (item.id === updated.id ? updated : item));
      return HttpResponse.json<IssueComment>(updated);
    },
  ),

  http.delete<{ id: string; commentId: string }>("*/api/v1/issues/:id/comments/:commentId", ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const issue = issues.find((item) => item.id === Number(params.id));
    if (!issue || !canViewIssue(caller, issue)) return notFound();

    const comment = comments.find((item) => item.id === Number(params.commentId) && item.issueId === issue.id);
    if (!comment) return problem(404, "Comment not found.");
    if (comment.authorId !== caller.id && caller.role !== "ADMIN") {
      return problem(403, "You do not have permission to delete this comment.");
    }

    comments = comments.filter((item) => item.id !== comment.id);
    return noContent();
  }),
];
