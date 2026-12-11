import { http, HttpResponse } from "msw";
import type {
  AnonymousFeedbackSummary,
  CreateFeedbackRequest,
  FeedbackDirection,
  FeedbackItem,
  PageResponse,
} from "@/features/feedback/api";
import type { components } from "@/lib/api/schema";
import { problem } from "./problem";

const MIN_ANONYMOUS_COHORT_SIZE = 3;

type UserProfile = components["schemas"]["UserProfile"];

const SEEDED_USERS: UserProfile[] = [
  {
    id: 1,
    email: "admin@onboarding.local",
    fullName: "Ada Admin",
    role: "ADMIN",
    managerId: null,
    managerName: null,
    startDate: null,
    active: true,
    mustChangePassword: false,
  },
  {
    id: 2,
    email: "manager@onboarding.local",
    fullName: "Morgan Manager",
    role: "MANAGER",
    managerId: null,
    managerName: null,
    startDate: null,
    active: true,
    mustChangePassword: false,
  },
  {
    id: 3,
    email: "recruit@onboarding.local",
    fullName: "Riley Recruit",
    role: "RECRUIT",
    managerId: 2,
    managerName: "Morgan Manager",
    startDate: "2026-01-05",
    active: true,
    mustChangePassword: false,
  },
  {
    id: 104,
    email: "jordan@onboarding.local",
    fullName: "Jordan Recruit",
    role: "RECRUIT",
    managerId: 2,
    managerName: "Morgan Manager",
    startDate: "2026-01-12",
    active: true,
    mustChangePassword: false,
  },
];

function seedFeedback(): FeedbackItem[] {
  return [
    {
      id: 101,
      authorId: 2,
      authorName: "Morgan Manager",
      recipientId: 3,
      recipientName: "Riley Recruit",
      direction: "MANAGER_TO_RECRUIT",
      rating: 5,
      body: "Great initiative during your first week setting up the local environment and documenting the steps.",
      anonymous: false,
      createdAt: "2026-02-10T14:30:00Z",
    },
    {
      id: 102,
      authorId: 3,
      authorName: "Riley Recruit",
      recipientId: 2,
      recipientName: "Morgan Manager",
      direction: "RECRUIT_TO_MANAGER",
      rating: 4,
      body: "The daily check-ins have been very helpful. A short architecture walkthrough would make week two even smoother.",
      anonymous: false,
      createdAt: "2026-02-09T11:15:00Z",
    },
    {
      id: 103,
      authorId: 2,
      authorName: "Morgan Manager",
      recipientId: 104,
      recipientName: "Jordan Recruit",
      direction: "MANAGER_TO_RECRUIT",
      rating: null,
      body: "Solid progress on the orientation checklist. Let us review your first pull request tomorrow.",
      anonymous: false,
      createdAt: "2026-02-08T09:00:00Z",
    },
    {
      id: 104,
      authorId: 104,
      authorName: "Jordan Recruit",
      recipientId: 2,
      recipientName: "Morgan Manager",
      direction: "RECRUIT_TO_MANAGER",
      rating: 5,
      body: "Clear expectations and quick answers whenever I got blocked on access setup.",
      anonymous: false,
      createdAt: "2026-02-07T16:45:00Z",
    },
  ];
}

let feedbackStore = seedFeedback();
let nextFeedbackId = 200;
let cohortSizeOverride: number | null = null;

/** Restores seeded feedback entries (call between tests). */
export function resetFeedbackMocks(items?: FeedbackItem[], options?: { cohortSize?: number | null }) {
  feedbackStore = items ? items.map((item) => ({ ...item })) : seedFeedback();
  nextFeedbackId = Math.max(200, ...feedbackStore.map((item) => item.id + 1));
  cohortSizeOverride = options?.cohortSize ?? null;
}

function caller(request: Request): UserProfile | undefined {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  if (!match) return undefined;
  const id = Number(match[1]);
  const seeded = SEEDED_USERS.find((user) => user.id === id && user.active);
  if (seeded) return seeded;
  // Support newly signed-up mock recruits (auth mock issues sequential IDs starting at 4).
  return {
    id,
    email: `recruit-${id}@onboarding.local`,
    fullName: `Recruit #${id}`,
    role: "RECRUIT",
    managerId: null,
    managerName: null,
    startDate: null,
    active: true,
    mustChangePassword: false,
  };
}

function teamRecruitIds(managerId: number): Set<number> {
  return new Set(SEEDED_USERS.filter((u) => u.role === "RECRUIT" && u.managerId === managerId).map((u) => u.id));
}

function inScope(user: UserProfile, item: FeedbackItem): boolean {
  if (user.role === "ADMIN") return true;
  if (user.role === "MANAGER") {
    if (item.anonymous) return false;
    if (item.authorId === user.id || item.recipientId === user.id) return true;
    const recruits = teamRecruitIds(user.id);
    return (item.authorId !== null && recruits.has(item.authorId)) || recruits.has(item.recipientId);
  }
  return item.authorId === user.id || item.recipientId === user.id;
}

function projectForViewer(user: UserProfile, item: FeedbackItem): FeedbackItem {
  if (item.anonymous && item.authorId !== user.id) {
    return {
      ...item,
      authorId: null,
      authorName: "Anonymous",
    };
  }
  return item;
}

function inDateRange(createdAt: string, from: string | null, to: string | null): boolean {
  const datePart = createdAt.slice(0, 10);
  if (from && datePart < from) return false;
  if (to && datePart > to) return false;
  return true;
}

const unauthorized = () => problem(401, "Authentication is required.");
const forbidden = (detail = "You do not have permission to perform this action.") => problem(403, detail);
const notFound = () => problem(404, "Feedback not found.");

export const feedbackHandlers = [
  http.get("*/api/v1/feedback", ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();

    const url = new URL(request.url);
    const direction = url.searchParams.get("direction") as FeedbackDirection | null;
    const recipientIdParam = url.searchParams.get("recipientId");
    const authorIdParam = url.searchParams.get("authorId");
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0);
    const size = Math.min(100, Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20));

    let filtered = feedbackStore.filter((item) => inScope(user, item));
    if (direction === "MANAGER_TO_RECRUIT" || direction === "RECRUIT_TO_MANAGER") {
      filtered = filtered.filter((item) => item.direction === direction);
    }
    if (recipientIdParam && /^\d+$/.test(recipientIdParam)) {
      const recipientId = Number(recipientIdParam);
      filtered = filtered.filter((item) => item.recipientId === recipientId);
    }
    if (authorIdParam && /^\d+$/.test(authorIdParam)) {
      const authorId = Number(authorIdParam);
      filtered = filtered.filter((item) => item.authorId === authorId);
    }

    const sorted = [...filtered]
      .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))
      .map((item) => projectForViewer(user, item));
    const start = page * size;
    const items = sorted.slice(start, start + size);

    return HttpResponse.json<PageResponse<FeedbackItem>>({
      items,
      page,
      size,
      totalElements: sorted.length,
    });
  }),

  http.post<never, CreateFeedbackRequest>("*/api/v1/feedback", async ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    if (user.role === "ADMIN") {
      return forbidden("Only managers and recruits can submit feedback.");
    }

    const payload = await request.json();
    const trimmedBody = typeof payload.body === "string" ? payload.body.trim() : "";
    const fieldErrors: { field: string; message: string }[] = [];

    if (!trimmedBody) {
      fieldErrors.push({ field: "body", message: "Feedback is required." });
    } else if (trimmedBody.length > 4000) {
      fieldErrors.push({ field: "body", message: "Feedback must be 4000 characters or fewer." });
    }

    const rating = payload.rating ?? null;
    if (rating !== null && (!Number.isInteger(rating) || rating < 1 || rating > 5)) {
      fieldErrors.push({ field: "rating", message: "Rating must be between 1 and 5." });
    }

    const anonymous = Boolean(payload.anonymous);
    if (anonymous && user.role !== "RECRUIT") {
      fieldErrors.push({ field: "anonymous", message: "Only recruits can submit anonymous feedback." });
    }

    if (fieldErrors.length > 0) {
      return problem(400, "Validation failed.", fieldErrors);
    }

    const recipient = SEEDED_USERS.find((candidate) => candidate.id === payload.recipientId && candidate.active);
    if (!recipient) return problem(404, "Recipient not found.");

    let direction: FeedbackDirection;
    if (user.role === "MANAGER") {
      if (recipient.role !== "RECRUIT" || recipient.managerId !== user.id) {
        return problem(404, "Recipient is not in your team.");
      }
      direction = "MANAGER_TO_RECRUIT";
    } else {
      if (user.managerId === null || recipient.id !== user.managerId) {
        return problem(404, "You can only give feedback to your assigned manager.");
      }
      direction = "RECRUIT_TO_MANAGER";
    }

    const created: FeedbackItem = {
      id: nextFeedbackId++,
      authorId: user.id,
      authorName: user.fullName,
      recipientId: recipient.id,
      recipientName: recipient.fullName,
      direction,
      rating,
      body: trimmedBody,
      anonymous,
      createdAt: new Date().toISOString(),
    };
    feedbackStore = [created, ...feedbackStore];
    return HttpResponse.json<FeedbackItem>(created, { status: 201 });
  }),

  http.get("*/api/v1/feedback/anonymous-summary", ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    if (user.role === "RECRUIT") {
      return forbidden("Only managers and administrators can view anonymous feedback summaries.");
    }

    const url = new URL(request.url);
    const from = url.searchParams.get("from") || null;
    const to = url.searchParams.get("to") || null;

    const cohortSize =
      cohortSizeOverride !== null
        ? cohortSizeOverride
        : user.role === "ADMIN"
          ? SEEDED_USERS.filter((u) => u.role === "RECRUIT" && u.active).length
          : teamRecruitIds(user.id).size;

    const eligible = cohortSize >= MIN_ANONYMOUS_COHORT_SIZE;
    if (!eligible) {
      return HttpResponse.json<AnonymousFeedbackSummary>({
        eligible: false,
        minCohortSize: MIN_ANONYMOUS_COHORT_SIZE,
        cohortSize,
        feedbackCount: null,
        ratedFeedbackCount: null,
        averageRating: null,
        comments: [],
      });
    }

    const matching = feedbackStore.filter((item) => {
      if (!item.anonymous) return false;
      if (!inDateRange(item.createdAt, from, to)) return false;
      if (user.role === "ADMIN") return true;
      return item.recipientId === user.id;
    });

    const rated = matching.filter((item) => item.rating !== null);
    const averageRating =
      rated.length > 0
        ? Math.round((rated.reduce((sum, item) => sum + (item.rating ?? 0), 0) / rated.length) * 10) / 10
        : null;

    return HttpResponse.json<AnonymousFeedbackSummary>({
      eligible: true,
      minCohortSize: MIN_ANONYMOUS_COHORT_SIZE,
      cohortSize,
      feedbackCount: matching.length,
      ratedFeedbackCount: rated.length,
      averageRating,
      comments: matching.map((item) => item.body),
    });
  }),

  http.get("*/api/v1/feedback/:id", ({ request, params }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const item = feedbackStore.find((entry) => entry.id === Number(params.id));
    if (!item || !inScope(user, item)) return notFound();
    return HttpResponse.json<FeedbackItem>(projectForViewer(user, item));
  }),

  http.delete("*/api/v1/feedback/:id", ({ request, params }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    if (user.role !== "ADMIN") return forbidden("Only administrators can delete feedback.");
    const id = Number(params.id);
    const exists = feedbackStore.some((entry) => entry.id === id);
    if (!exists) return notFound();
    feedbackStore = feedbackStore.filter((entry) => entry.id !== id);
    return new HttpResponse(null, { status: 204 });
  }),

  http.get("*/api/v1/users", ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    if (user.role === "RECRUIT") return forbidden();

    const url = new URL(request.url);
    const role = url.searchParams.get("role");
    const activeParam = url.searchParams.get("active");
    const managerIdParam = url.searchParams.get("managerId");
    const q = url.searchParams.get("q")?.trim().toLowerCase();
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0);
    const size = Math.min(100, Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20));

    let items =
      user.role === "MANAGER"
        ? SEEDED_USERS.filter((u) => u.role === "RECRUIT" && u.managerId === user.id)
        : [...SEEDED_USERS];

    if (role) items = items.filter((u) => u.role === role);
    if (activeParam === "true") items = items.filter((u) => u.active);
    if (activeParam === "false") items = items.filter((u) => !u.active);
    if (managerIdParam && /^\d+$/.test(managerIdParam)) {
      items = items.filter((u) => u.managerId === Number(managerIdParam));
    }
    if (q) {
      items = items.filter((u) => u.fullName.toLowerCase().includes(q) || u.email.toLowerCase().includes(q));
    }

    const start = page * size;
    return HttpResponse.json<PageResponse<UserProfile>>({
      items: items.slice(start, start + size),
      page,
      size,
      totalElements: items.length,
    });
  }),
];
