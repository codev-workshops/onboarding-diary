import { z } from "zod";

export const NOTE_TITLE_MAX = 200;
export const NOTE_BODY_MAX = 20_000;

const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

/** Returns today's local date in YYYY-MM-DD format (matches DATE entry_date in G18). */
export function todayIsoDate(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

export const noteSchema = z.object({
  entryDate: z.string().trim().regex(DATE_PATTERN, "Entry date must be in YYYY-MM-DD format"),
  title: z
    .string()
    .trim()
    .min(1, "Title is required")
    .max(NOTE_TITLE_MAX, `Title must be at most ${NOTE_TITLE_MAX} characters`),
  body: z
    .string()
    .trim()
    .min(1, "Note content is required")
    .max(NOTE_BODY_MAX, `Note content must be at most ${NOTE_BODY_MAX.toLocaleString()} characters`),
  isPrivate: z.boolean(),
});

export type NoteFormValues = z.infer<typeof noteSchema>;
