import {
  EntryDate,
  hasValidResolution,
  ISSUE_SEVERITY_LABELS,
  ISSUE_STATUS_LABELS,
  IssueDescription,
  IssueSeverity,
  IssueStatus,
  IssueTitle,
  type IsoDate,
  RESOLUTION_NOTES_REQUIRED,
  ResolutionNotes,
} from '@onboarding-diary/shared';
import { z } from 'zod';
import { optionsFrom } from '../../components/ui/options';
import { useEntryListPath } from '../entries/entry-list';
import { useEntryScope } from '../entries/entry-scope';

export const SEVERITY_OPTIONS = optionsFrom(ISSUE_SEVERITY_LABELS);
export const ISSUE_STATUS_OPTIONS = optionsFrom(ISSUE_STATUS_LABELS);

/** The issue list with the filters it had when the user left it, if they came from it. */
export function useIssueListPath(): string {
  return useEntryListPath(useEntryScope().path('/issues'));
}

/**
 * The shared issue rules, plus the owner's earliest entry date and friendlier messages.
 * An edited issue's saved date stays valid even if the allowed window has moved since.
 */
export function issueFormFor(earliestDate: IsoDate, savedDate?: IsoDate) {
  return z
    .strictObject({
      date: EntryDate.refine(
        (d) => d === savedDate || d >= earliestDate,
        `Must be on or after ${earliestDate}`,
      ),
      title: IssueTitle,
      description: IssueDescription,
      severity: z.string().pipe(z.enum(IssueSeverity.options, { error: 'Choose a severity' })),
      status: IssueStatus,
      resolutionNotes: ResolutionNotes,
    })
    .refine((v) => hasValidResolution(v.status, v.resolutionNotes), {
      path: ['resolutionNotes'],
      message: RESOLUTION_NOTES_REQUIRED,
    });
}
