import { http, HttpResponse } from "msw";
import {
  SEARCH_ENTITY_TYPES,
  type HighlightSpan,
  type SearchEntityType,
  type SearchGroup,
  type SearchHit,
  type SearchResponse,
} from "@/features/search/types";
import { problem } from "./problem";

type Role = "ADMIN" | "MANAGER" | "RECRUIT";

interface MockSearchUser {
  id: number;
  fullName: string;
  role: Role;
  managerId: number | null;
}

const SEARCH_USERS: MockSearchUser[] = [
  { id: 1, fullName: "Ada Admin", role: "ADMIN", managerId: null },
  { id: 2, fullName: "Morgan Manager", role: "MANAGER", managerId: null },
  { id: 3, fullName: "Riley Recruit", role: "RECRUIT", managerId: 2 },
  { id: 104, fullName: "Alex Newhire", role: "RECRUIT", managerId: 2 },
  { id: 105, fullName: "Casey Other", role: "RECRUIT", managerId: 99 },
];

interface SearchRecord {
  id: number;
  type: SearchEntityType;
  title: string;
  snippet: string;
  timestamp: string;
  targetUrl: string;
  subtitle: string | null;
  ownerId: number;
  secondaryUserId?: number;
  isPrivate?: boolean;
}

const SEEDED_RECORDS: SearchRecord[] = [
  // Tasks (mirrors mocks/handlers/tasks.ts)
  {
    id: 1,
    type: "TASK",
    title: "Set up local dev environment",
    snippet: "Install Java 21, Node 26, and verify the backend starts locally.",
    timestamp: "2026-01-10T09:00:00Z",
    targetUrl: "/tasks?highlight=1",
    subtitle: "Access setup · To do · Riley Recruit",
    ownerId: 3,
  },
  {
    id: 2,
    type: "TASK",
    title: "Complete security training",
    snippet: "Finish the mandatory onboarding security module.",
    timestamp: "2026-01-11T09:00:00Z",
    targetUrl: "/tasks?highlight=2",
    subtitle: "Training · In progress · Riley Recruit",
    ownerId: 3,
  },
  {
    id: 3,
    type: "TASK",
    title: "Request VPN certificate",
    snippet: "Waiting on IT ticket approval for staging VPN access.",
    timestamp: "2026-01-12T09:00:00Z",
    targetUrl: "/tasks?highlight=3",
    subtitle: "Access setup · Blocked · Riley Recruit",
    ownerId: 3,
  },
  {
    id: 5,
    type: "TASK",
    title: "Read architecture docs",
    snippet: "Review docs/architecture.md and docs/api-spec.md.",
    timestamp: "2026-01-13T09:00:00Z",
    targetUrl: "/tasks?highlight=5",
    subtitle: "Documentation · To do · Alex Newhire",
    ownerId: 104,
  },
  {
    id: 6,
    type: "TASK",
    title: "Ship starter project PR",
    snippet: "Deliver the first small feature PR for onboarding.",
    timestamp: "2026-01-14T09:00:00Z",
    targetUrl: "/tasks?highlight=6",
    subtitle: "Project · To do · Casey Other",
    ownerId: 105,
  },

  // Issues (mirrors mocks/handlers/issues.ts)
  {
    id: 101,
    type: "ISSUE",
    title: "VPN access not provisioned",
    snippet: "Cannot connect to the staging VPN with my new corporate laptop credentials.",
    timestamp: "2026-01-10T09:00:00Z",
    targetUrl: "/issues/101",
    subtitle: "HIGH · Open · Riley Recruit",
    ownerId: 3,
    secondaryUserId: 2,
  },
  {
    id: 102,
    type: "ISSUE",
    title: "Missing GitHub team permissions",
    snippet: "Need read/write access to the onboarding-diary repository before sprint kickoff.",
    timestamp: "2026-01-11T10:30:00Z",
    targetUrl: "/issues/102",
    subtitle: "MEDIUM · In progress · Riley Recruit",
    ownerId: 3,
    secondaryUserId: 2,
  },
  {
    id: 103,
    type: "ISSUE",
    title: "Local database seed script fails",
    snippet: "Running the initial Flyway migration throws a checksum error on H2.",
    timestamp: "2026-01-12T08:15:00Z",
    targetUrl: "/issues/103",
    subtitle: "HIGH · Resolved · Riley Recruit",
    ownerId: 3,
    secondaryUserId: 2,
  },

  // Feedback (mirrors mocks/handlers/feedback.ts)
  {
    id: 101,
    type: "FEEDBACK",
    title: "Feedback from Morgan Manager to Riley Recruit",
    snippet: "Great initiative during your first week setting up the local environment and documenting the steps.",
    timestamp: "2026-02-10T14:30:00Z",
    targetUrl: "/feedback?highlight=101",
    subtitle: "Manager to recruit · 5/5",
    ownerId: 3,
    secondaryUserId: 2,
  },
  {
    id: 102,
    type: "FEEDBACK",
    title: "Feedback from Riley Recruit to Morgan Manager",
    snippet:
      "The daily check-ins have been very helpful. A short architecture walkthrough would make week two even smoother.",
    timestamp: "2026-02-09T11:15:00Z",
    targetUrl: "/feedback?highlight=102",
    subtitle: "Recruit to manager · 4/5",
    ownerId: 3,
    secondaryUserId: 2,
  },
  {
    id: 104,
    type: "FEEDBACK",
    title: "Feedback from Alex Newhire to Morgan Manager",
    snippet: "Clear expectations and quick answers whenever I got blocked on VPN and access setup.",
    timestamp: "2026-02-07T16:45:00Z",
    targetUrl: "/feedback?highlight=104",
    subtitle: "Recruit to manager · 5/5",
    ownerId: 104,
    secondaryUserId: 2,
  },

  // Notes (mirrors mocks/handlers/notes.ts)
  {
    id: 1,
    type: "NOTE",
    title: "Day 1 setup and laptop configuration",
    snippet: "Completed workstation setup, VPN access, and met with Morgan to review the 30-60-90 plan.",
    timestamp: "2026-01-06T09:30:00Z",
    targetUrl: "/notes?highlight=1",
    subtitle: "Shared · Riley Recruit",
    ownerId: 3,
    isPrivate: false,
  },
  {
    id: 2,
    type: "NOTE",
    title: "Personal reflections on codebase walkthrough",
    snippet:
      "The domain model is clear, though I want to revisit Flyway migrations and Spring Security filters privately.",
    timestamp: "2026-01-08T16:15:00Z",
    targetUrl: "/notes?highlight=2",
    subtitle: "Private · Riley Recruit",
    ownerId: 3,
    isPrivate: true,
  },
  {
    id: 4,
    type: "NOTE",
    title: "1:1 prep notes for Q1 cohort",
    snippet: "Check in on Riley's environment setup and discuss upcoming project milestone.",
    timestamp: "2026-01-10T11:00:00Z",
    targetUrl: "/notes?highlight=4",
    subtitle: "Private · Morgan Manager",
    ownerId: 2,
    isPrivate: true,
  },
  {
    id: 5,
    type: "NOTE",
    title: "Programme checklist updates",
    snippet: "Updated onboarding handbook links and verified seeded dev accounts.",
    timestamp: "2026-01-09T14:20:00Z",
    targetUrl: "/notes?highlight=5",
    subtitle: "Private · Ada Admin",
    ownerId: 1,
    isPrivate: true,
  },
];

function getCaller(request: Request): MockSearchUser | undefined {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  if (!match) return undefined;
  const id = Number(match[1]);
  return (
    SEARCH_USERS.find((user) => user.id === id) ?? {
      id,
      fullName: `Recruit #${id}`,
      role: "RECRUIT",
      managerId: null,
    }
  );
}

function isVisibleTo(record: SearchRecord, caller: MockSearchUser): boolean {
  if (record.type === "NOTE") {
    if (record.ownerId === caller.id) return true;
    if (record.isPrivate) return false;
    if (caller.role === "MANAGER") {
      const author = SEARCH_USERS.find((u) => u.id === record.ownerId);
      return author?.managerId === caller.id;
    }
    return false;
  }

  if (caller.role === "ADMIN") return true;
  if (caller.role === "RECRUIT") {
    return record.ownerId === caller.id || record.secondaryUserId === caller.id;
  }

  // MANAGER: own records or records of their recruits
  if (record.ownerId === caller.id || record.secondaryUserId === caller.id) return true;
  const owner = SEARCH_USERS.find((u) => u.id === record.ownerId);
  return owner?.managerId === caller.id;
}

function findHighlights(text: string, query: string): HighlightSpan[] {
  const lowerText = text.toLowerCase();
  const lowerQuery = query.toLowerCase();
  const spans: HighlightSpan[] = [];

  let index = lowerText.indexOf(lowerQuery);
  while (index !== -1) {
    spans.push({ start: index, end: index + lowerQuery.length });
    index = lowerText.indexOf(lowerQuery, index + lowerQuery.length);
  }

  if (spans.length > 0) return spans;

  const terms = lowerQuery.split(/\s+/).filter((term) => term.length >= 2);
  for (const term of terms) {
    let pos = lowerText.indexOf(term);
    while (pos !== -1) {
      spans.push({ start: pos, end: pos + term.length });
      pos = lowerText.indexOf(term, pos + term.length);
    }
  }
  return spans;
}

export const searchHandlers = [
  http.get("*/api/v1/search", ({ request }) => {
    const caller = getCaller(request);
    if (!caller) return problem(401, "Authentication is required.");

    const url = new URL(request.url);
    const q = (url.searchParams.get("q") ?? "").trim();
    if (q.length < 2) {
      return problem(400, "Search query must be at least 2 characters.", [
        { field: "q", message: "Query must be at least 2 characters." },
      ]);
    }

    const rawTypes = url.searchParams
      .getAll("types")
      .flatMap((value) => value.split(","))
      .map((value) => value.trim().toUpperCase())
      .filter(Boolean);

    let allowedTypes: SearchEntityType[] = [...SEARCH_ENTITY_TYPES];
    if (rawTypes.length > 0) {
      const invalid = rawTypes.find((t) => !SEARCH_ENTITY_TYPES.includes(t as SearchEntityType));
      if (invalid) {
        return problem(400, `Unsupported entity type: ${invalid}.`);
      }
      allowedTypes = SEARCH_ENTITY_TYPES.filter((type) => rawTypes.includes(type));
    }

    const from = url.searchParams.get("from")?.trim() || null;
    const to = url.searchParams.get("to")?.trim() || null;
    if (from && to && from > to) {
      return problem(400, "From date must be on or before To date.");
    }

    const parsedLimit = Number.parseInt(url.searchParams.get("limitPerType") ?? "5", 10);
    const limitPerType = Number.isFinite(parsedLimit) ? Math.min(50, Math.max(1, parsedLimit)) : 5;

    const groups: SearchGroup[] = [];
    let totalMatches = 0;

    for (const type of allowedTypes) {
      const matches: SearchHit[] = [];

      for (const record of SEEDED_RECORDS) {
        if (record.type !== type) continue;
        if (!isVisibleTo(record, caller)) continue;

        const recordDate = record.timestamp.slice(0, 10);
        if (from && recordDate < from) continue;
        if (to && recordDate > to) continue;

        const titleHighlights = findHighlights(record.title, q);
        const snippetHighlights = findHighlights(record.snippet, q);
        if (titleHighlights.length === 0 && snippetHighlights.length === 0) continue;

        matches.push({
          id: record.id,
          type: record.type,
          title: record.title,
          snippet: record.snippet,
          titleHighlights,
          snippetHighlights,
          timestamp: record.timestamp,
          targetUrl: record.targetUrl,
          subtitle: record.subtitle,
        });
      }

      if (matches.length > 0) {
        matches.sort((a, b) => b.timestamp.localeCompare(a.timestamp));
        totalMatches += matches.length;
        groups.push({
          type,
          totalCount: matches.length,
          items: matches.slice(0, limitPerType),
        });
      }
    }

    return HttpResponse.json<SearchResponse>({
      query: q,
      from,
      to,
      totalMatches,
      groups,
    });
  }),
];
