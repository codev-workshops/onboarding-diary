import { z } from 'zod';
import { IsoDate, isNotAfterToday, NOT_IN_FUTURE } from './dates.js';
import { EntryOwner, FROM_AFTER_TO, fromBeforeTo, Uuid } from './entries.js';
import { IssueSeverity } from './enums.js';

export const DASHBOARD_RECENT_LIMIT = 5;

/** Spec §6.5 / §8.5: `GET /dashboard`. Omitted `from`/`to` means all time. */
export const DashboardQuery = z
  .strictObject({
    ownerId: Uuid.optional(),
    from: IsoDate.optional(),
    to: IsoDate.refine(isNotAfterToday, NOT_IN_FUTURE).optional(),
  })
  .refine(fromBeforeTo, FROM_AFTER_TO);
export type DashboardQuery = z.infer<typeof DashboardQuery>;

export const EntryType = z.enum(['task', 'issue', 'feedback', 'note']);
export type EntryType = z.infer<typeof EntryType>;

export const ENTRY_TYPE_LABELS: Record<EntryType, string> = {
  task: 'Task',
  issue: 'Issue',
  feedback: 'Feedback',
  note: 'Note',
};

const Count = z.number().int().nonnegative();

export const RecentEntry = z.object({
  type: EntryType,
  id: z.uuid(),
  date: IsoDate,
  /** The title, or a feedback note's subject. */
  title: z.string(),
  owner: EntryOwner,
});
export type RecentEntry = z.infer<typeof RecentEntry>;

export const DashboardSummary = z.object({
  counts: z.object({ tasks: Count, issues: Count, feedback: Count, notes: Count }),
  /** `pct` is rounded to one decimal place. */
  taskCompletion: z.object({ done: Count, total: Count, pct: z.number().min(0).max(100) }),
  openIssues: z.object({
    total: Count,
    bySeverity: z.record(IssueSeverity, Count),
  }),
  recent: z.array(RecentEntry).max(DASHBOARD_RECENT_LIMIT),
});
export type DashboardSummary = z.infer<typeof DashboardSummary>;

export const DashboardResponse = z.object({ data: DashboardSummary });
export type DashboardResponse = z.infer<typeof DashboardResponse>;
