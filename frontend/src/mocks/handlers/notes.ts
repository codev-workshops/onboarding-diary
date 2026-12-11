import { http, HttpResponse } from "msw";
import type { Note, NotePage, NoteRequest } from "@/features/notes/api";
import { NOTE_BODY_MAX, NOTE_TITLE_MAX } from "@/features/notes/schemas";
import { problem } from "./problem";

type MockAccount = {
  id: number;
  fullName: string;
  role: "ADMIN" | "MANAGER" | "RECRUIT";
  managerId: number | null;
};

const MOCK_ACCOUNTS: MockAccount[] = [
  { id: 1, fullName: "Ada Admin", role: "ADMIN", managerId: null },
  { id: 2, fullName: "Morgan Manager", role: "MANAGER", managerId: null },
  { id: 3, fullName: "Riley Recruit", role: "RECRUIT", managerId: 2 },
];

function seedNotes(): Note[] {
  return [
    {
      id: 1,
      authorId: 3,
      authorName: "Riley Recruit",
      entryDate: "2026-01-06",
      title: "Day 1 setup and laptop configuration",
      body: "Completed workstation setup, VPN access, and met with Morgan to review the 30-60-90 plan.",
      isPrivate: false,
      createdAt: "2026-01-06T09:30:00Z",
      updatedAt: "2026-01-06T09:30:00Z",
    },
    {
      id: 2,
      authorId: 3,
      authorName: "Riley Recruit",
      entryDate: "2026-01-08",
      title: "Personal reflections on codebase walkthrough",
      body: "The domain model is clear, though I want to revisit Flyway migrations and Spring Security filters privately.",
      isPrivate: true,
      createdAt: "2026-01-08T16:15:00Z",
      updatedAt: "2026-01-08T16:15:00Z",
    },
    {
      id: 3,
      authorId: 3,
      authorName: "Riley Recruit",
      entryDate: "2026-01-12",
      title: "Week 2 pairing summary",
      body: "Paired on the auth endpoints and wrote my first integration test. Ready to take on a feature ticket.",
      isPrivate: false,
      createdAt: "2026-01-12T17:00:00Z",
      updatedAt: "2026-01-12T17:00:00Z",
    },
    {
      id: 4,
      authorId: 2,
      authorName: "Morgan Manager",
      entryDate: "2026-01-10",
      title: "1:1 prep notes for Q1 cohort",
      body: "Check in on Riley's environment setup and discuss upcoming project milestone.",
      isPrivate: true,
      createdAt: "2026-01-10T11:00:00Z",
      updatedAt: "2026-01-10T11:00:00Z",
    },
    {
      id: 5,
      authorId: 1,
      authorName: "Ada Admin",
      entryDate: "2026-01-09",
      title: "Programme checklist updates",
      body: "Updated onboarding handbook links and verified seeded dev accounts.",
      isPrivate: true,
      createdAt: "2026-01-09T14:20:00Z",
      updatedAt: "2026-01-09T14:20:00Z",
    },
  ];
}

let notes: Note[] = seedNotes();
let nextId = 6;

/** Restores seeded diary notes (called between tests). */
export function resetNotesMocks(initial?: Note[]) {
  notes = initial ? initial.map((note) => ({ ...note })) : seedNotes();
  nextId = notes.reduce((max, note) => Math.max(max, note.id), 0) + 1;
}

function getCaller(request: Request): MockAccount | undefined {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  if (!match) return undefined;
  const userId = Number(match[1]);
  const seeded = MOCK_ACCOUNTS.find((account) => account.id === userId);
  if (seeded) return seeded;
  // Support recruits created via mock signup (id > seeded users) in auth.ts.
  return { id: userId, fullName: `Recruit #${userId}`, role: "RECRUIT", managerId: null };
}

/** G9 visibility: own notes always; managers also see shared notes of their recruits; private notes never leak. */
function isVisibleTo(note: Note, caller: MockAccount): boolean {
  if (note.authorId === caller.id) return true;
  if (note.isPrivate) return false;
  if (caller.role === "MANAGER") {
    const author = MOCK_ACCOUNTS.find((account) => account.id === note.authorId);
    return author?.managerId === caller.id;
  }
  return false;
}

function validateNoteBody(body: Partial<NoteRequest>) {
  const errors: { field: string; message: string }[] = [];
  const entryDate = typeof body.entryDate === "string" ? body.entryDate.trim() : "";
  const title = typeof body.title === "string" ? body.title.trim() : "";
  const content = typeof body.body === "string" ? body.body.trim() : "";

  if (!/^\d{4}-\d{2}-\d{2}$/.test(entryDate)) {
    errors.push({ field: "entryDate", message: "Entry date must be in YYYY-MM-DD format" });
  }
  if (!title) {
    errors.push({ field: "title", message: "Title is required" });
  } else if (title.length > NOTE_TITLE_MAX) {
    errors.push({ field: "title", message: `Title must be at most ${NOTE_TITLE_MAX} characters` });
  }
  if (!content) {
    errors.push({ field: "body", message: "Note content is required" });
  } else if (content.length > NOTE_BODY_MAX) {
    errors.push({ field: "body", message: `Note content must be at most ${NOTE_BODY_MAX} characters` });
  }

  return {
    errors,
    cleaned: {
      entryDate,
      title,
      body: content,
      isPrivate: typeof body.isPrivate === "boolean" ? body.isPrivate : true,
    },
  };
}

const unauthorized = () => problem(401, "Authentication is required.");

export const notesHandlers = [
  http.get("*/api/v1/notes", ({ request }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const url = new URL(request.url);
    const authorIdParam = url.searchParams.get("authorId");
    const from = url.searchParams.get("from")?.trim() || "";
    const to = url.searchParams.get("to")?.trim() || "";
    const q = url.searchParams.get("q")?.trim().toLowerCase() || "";
    const page = Math.max(0, Number.parseInt(url.searchParams.get("page") ?? "0", 10) || 0);
    const rawSize = Number.parseInt(url.searchParams.get("size") ?? "20", 10) || 20;
    const size = Math.min(100, Math.max(1, rawSize));

    let filtered = notes.filter((note) => isVisibleTo(note, caller));

    if (authorIdParam) {
      const authorId = Number(authorIdParam);
      filtered = filtered.filter((note) => note.authorId === authorId);
    }
    if (from) {
      filtered = filtered.filter((note) => note.entryDate >= from);
    }
    if (to) {
      filtered = filtered.filter((note) => note.entryDate <= to);
    }
    if (q) {
      filtered = filtered.filter((note) => note.title.toLowerCase().includes(q) || note.body.toLowerCase().includes(q));
    }

    filtered.sort((a, b) => b.entryDate.localeCompare(a.entryDate) || b.id - a.id);

    const start = page * size;
    const items = filtered.slice(start, start + size);

    return HttpResponse.json<NotePage>({
      items,
      page,
      size,
      totalElements: filtered.length,
    });
  }),

  http.get("*/api/v1/notes/:id", ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const id = Number(params.id);
    const note = notes.find((item) => item.id === id);
    if (!note || !isVisibleTo(note, caller)) {
      return problem(404, "Note not found.");
    }
    return HttpResponse.json<Note>(note);
  }),

  http.post<never, Partial<NoteRequest>>("*/api/v1/notes", async ({ request }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const payload = await request.json();
    const { errors, cleaned } = validateNoteBody(payload);
    if (errors.length > 0) {
      return problem(400, "Validation failed.", errors);
    }

    const now = new Date().toISOString();
    const created: Note = {
      id: nextId++,
      authorId: caller.id,
      authorName: caller.fullName,
      entryDate: cleaned.entryDate,
      title: cleaned.title,
      body: cleaned.body,
      isPrivate: cleaned.isPrivate,
      createdAt: now,
      updatedAt: now,
    };
    notes.push(created);
    return HttpResponse.json<Note>(created, { status: 201 });
  }),

  http.put<{ id: string }, Partial<NoteRequest>>("*/api/v1/notes/:id", async ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const id = Number(params.id);
    const index = notes.findIndex((item) => item.id === id);
    const existing = index >= 0 ? notes[index] : undefined;
    if (!existing || !isVisibleTo(existing, caller)) {
      return problem(404, "Note not found.");
    }
    if (existing.authorId !== caller.id) {
      return problem(403, "Only the author can edit this note.");
    }

    const payload = await request.json();
    const { errors, cleaned } = validateNoteBody(payload);
    if (errors.length > 0) {
      return problem(400, "Validation failed.", errors);
    }

    const updated: Note = {
      ...existing,
      entryDate: cleaned.entryDate,
      title: cleaned.title,
      body: cleaned.body,
      isPrivate: cleaned.isPrivate,
      updatedAt: new Date().toISOString(),
    };
    notes[index] = updated;
    return HttpResponse.json<Note>(updated);
  }),

  http.delete<{ id: string }>("*/api/v1/notes/:id", ({ request, params }) => {
    const caller = getCaller(request);
    if (!caller) return unauthorized();

    const id = Number(params.id);
    const index = notes.findIndex((item) => item.id === id);
    const existing = index >= 0 ? notes[index] : undefined;
    if (!existing || !isVisibleTo(existing, caller)) {
      return problem(404, "Note not found.");
    }
    if (existing.authorId !== caller.id) {
      return problem(403, "Only the author can delete this note.");
    }

    notes.splice(index, 1);
    return new HttpResponse(null, { status: 204 });
  }),
];
