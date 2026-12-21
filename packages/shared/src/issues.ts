import { z } from 'zod';
import { IsoDate } from './dates.js';
import {
  csvEnum,
  EntryDate,
  EntryOwner,
  FROM_AFTER_TO,
  fromBeforeTo,
  ListQueryBase,
  listResponse,
  optionalText,
} from './entries.js';
import { IssueSeverity, IssueStatus } from './enums.js';

export const ISSUE_TITLE_MAX = 120;
export const ISSUE_TEXT_MAX = 2000;
export const ISSUE_TEXT_MIN = 10;

export const IssueTitle = z
  .string()
  .trim()
  .min(3, 'Must be at least 3 characters')
  .max(ISSUE_TITLE_MAX, `Must be at most ${ISSUE_TITLE_MAX} characters`);

export const IssueDescription = z
  .string()
  .trim()
  .min(ISSUE_TEXT_MIN, `Must be at least ${ISSUE_TEXT_MIN} characters`)
  .max(ISSUE_TEXT_MAX, `Must be at most ${ISSUE_TEXT_MAX} characters`);

/** Required (10–2000) when resolving; otherwise optional, and an empty string clears it. */
export const ResolutionNotes = optionalText(ISSUE_TEXT_MAX);
export const RESOLUTION_NOTES_REQUIRED = `Required when resolving (at least ${ISSUE_TEXT_MIN} characters)`;

/** Spec §8.2: an issue whose status is RESOLVED must have resolution notes of 10+ characters. */
export function hasValidResolution(status: IssueStatus, notes: string | null | undefined): boolean {
  return status !== 'RESOLVED' || (notes ?? '').trim().length >= ISSUE_TEXT_MIN;
}

const issueFields = {
  date: EntryDate,
  title: IssueTitle,
  description: IssueDescription,
  severity: IssueSeverity,
  status: IssueStatus,
  resolutionNotes: ResolutionNotes.optional(),
};

export const CreateIssueRequest = z
  .strictObject(issueFields)
  .refine((v) => hasValidResolution(v.status, v.resolutionNotes), {
    path: ['resolutionNotes'],
    message: RESOLUTION_NOTES_REQUIRED,
  });
export type CreateIssueRequest = z.infer<typeof CreateIssueRequest>;

/** Partial; the resolution rule is checked against the merged issue by the API. */
export const UpdateIssueRequest = z.strictObject(issueFields).partial();
export type UpdateIssueRequest = z.infer<typeof UpdateIssueRequest>;

/** What the Resolve dialog sends, as a PATCH: just the new status and the notes. */
export const ResolveIssueRequest = z.strictObject({
  status: z.literal('RESOLVED'),
  resolutionNotes: z
    .string()
    .trim()
    .min(ISSUE_TEXT_MIN, RESOLUTION_NOTES_REQUIRED)
    .max(ISSUE_TEXT_MAX, `Must be at most ${ISSUE_TEXT_MAX} characters`),
});
export type ResolveIssueRequest = z.infer<typeof ResolveIssueRequest>;

export const IssueSort = z.enum(['date:desc', 'date:asc', 'severity:desc', 'createdAt:desc']);
export type IssueSort = z.infer<typeof IssueSort>;

export const ISSUE_SORT_LABELS: Record<IssueSort, string> = {
  'date:desc': 'Newest first',
  'date:asc': 'Oldest first',
  'severity:desc': 'Most severe',
  'createdAt:desc': 'Recently added',
};

export const IssueListQuery = ListQueryBase.extend({
  status: csvEnum(IssueStatus).optional(),
  severity: csvEnum(IssueSeverity).optional(),
  sort: IssueSort.default('date:desc'),
}).refine(fromBeforeTo, FROM_AFTER_TO);
export type IssueListQuery = z.output<typeof IssueListQuery>;

export const Issue = z.object({
  id: z.uuid(),
  owner: EntryOwner,
  date: IsoDate,
  title: z.string(),
  description: z.string(),
  severity: IssueSeverity,
  status: IssueStatus,
  resolutionNotes: z.string().nullable(),
  resolvedAt: z.iso.datetime().nullable(),
  createdAt: z.iso.datetime(),
  updatedAt: z.iso.datetime(),
});
export type Issue = z.infer<typeof Issue>;

export const IssueResponse = z.object({ data: Issue });
export type IssueResponse = z.infer<typeof IssueResponse>;

export const IssueListResponse = listResponse(Issue);
export type IssueListResponse = z.infer<typeof IssueListResponse>;
