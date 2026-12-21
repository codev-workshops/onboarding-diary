import { z } from 'zod';

const NoteDraft = z.object({
  values: z.object({
    date: z.string(),
    title: z.string(),
    content: z.string(),
    tags: z.array(z.string()),
  }),
  savedAt: z.iso.datetime(),
  /** The note's `updatedAt` the draft was based on (`null` for a new note). */
  baseUpdatedAt: z.string().nullable(),
});
export type NoteDraft = z.infer<typeof NoteDraft>;
export type NoteDraftValues = NoteDraft['values'];

/** One draft per user and note, so a shared browser never shows someone else's draft. */
export function noteDraftKey(userId: string, noteId?: string): string {
  return `onboarding-diary:note-draft:${userId}:${noteId ?? 'new'}`;
}

// localStorage can be unavailable or full (e.g. private browsing); drafts are best-effort.
export function readNoteDraft(key: string): NoteDraft | null {
  try {
    const raw = localStorage.getItem(key);
    return raw ? (NoteDraft.safeParse(JSON.parse(raw)).data ?? null) : null;
  } catch {
    return null;
  }
}

export function writeNoteDraft(key: string, draft: NoteDraft): void {
  try {
    localStorage.setItem(key, JSON.stringify(draft));
  } catch {
    // Ignore: see above.
  }
}

export function clearNoteDraft(key: string): void {
  try {
    localStorage.removeItem(key);
  } catch {
    // Ignore: see above.
  }
}
