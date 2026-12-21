import { z } from 'zod';
import { PublicUser } from './auth.js';
import { DashboardSummary } from './dashboard.js';
import { IsoDate, isNotAfterToday, NOT_IN_FUTURE } from './dates.js';
import { FROM_AFTER_TO, fromBeforeTo, Uuid } from './entries.js';
import { ReportFormat, ReportType } from './enums.js';
import { Feedback } from './feedback.js';
import { Issue } from './issues.js';
import { Note } from './notes.js';
import { Task } from './tasks.js';
import { BooleanParam } from './users.js';

export const REPORT_MAX_DAYS = 366;
export const REPORT_PREVIEW_ROWS = 10;
export const REPORT_EXPORTS_PER_MINUTE = 10;

/** Days from `from` to `to`, counting both. */
export function rangeDays(from: IsoDate, to: IsoDate): number {
  return Math.round((Date.parse(to) - Date.parse(from)) / 86_400_000) + 1;
}

/** Spec §6.6 / §8.5. `ownerId` is required for managers and admins (checked by the API). */
export const ReportQuery = z
  .strictObject({
    ownerId: Uuid.optional(),
    from: IsoDate,
    to: IsoDate.refine(isNotAfterToday, NOT_IN_FUTURE),
    type: ReportType,
    includeNotes: BooleanParam.default(false),
    format: ReportFormat,
  })
  .refine(fromBeforeTo, FROM_AFTER_TO)
  .refine((v) => !fromBeforeTo(v) || rangeDays(v.from, v.to) <= REPORT_MAX_DAYS, {
    path: ['to'],
    message: `Range must be at most ${REPORT_MAX_DAYS} days`,
  })
  .refine((v) => !v.includeNotes || v.type === 'combined', {
    path: ['includeNotes'],
    message: 'Only allowed for combined reports',
  });
export type ReportQuery = z.infer<typeof ReportQuery>;

export const ReportSection = z.enum(['tasks', 'issues', 'feedback', 'notes']);
export type ReportSection = z.infer<typeof ReportSection>;

export const REPORT_TYPE_LABELS: Record<ReportType, string> = {
  tasks: 'Tasks',
  issues: 'Issues',
  feedback: 'Feedback',
  combined: 'Combined',
};

/** The sections a report of this type contains, in report order. */
export function reportSections(type: ReportType, includeNotes: boolean): ReportSection[] {
  if (type !== 'combined') return [type];
  return includeNotes ? ['tasks', 'issues', 'feedback', 'notes'] : ['tasks', 'issues', 'feedback'];
}

const section = <T extends z.ZodType>(row: T) =>
  z.object({ total: z.number().int().nonnegative(), rows: z.array(row) });

export const ReportOwner = PublicUser.pick({
  id: true,
  name: true,
  department: true,
  startDate: true,
});
export type ReportOwner = z.infer<typeof ReportOwner>;

export const ReportPreview = z.object({
  owner: ReportOwner,
  from: IsoDate,
  to: IsoDate,
  type: ReportType,
  includeNotes: z.boolean(),
  /** Covers every entry type in the range, whatever the report type. */
  summary: DashboardSummary.omit({ recent: true }),
  /** The first `REPORT_PREVIEW_ROWS` rows of each included section, oldest first. */
  sections: z.object({
    tasks: section(Task).optional(),
    issues: section(Issue).optional(),
    feedback: section(Feedback).optional(),
    notes: section(Note).optional(),
  }),
});
export type ReportPreview = z.infer<typeof ReportPreview>;

export const ReportPreviewResponse = z.object({ data: ReportPreview });
export type ReportPreviewResponse = z.infer<typeof ReportPreviewResponse>;
