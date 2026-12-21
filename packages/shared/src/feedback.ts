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
} from './entries.js';
import { FeedbackType } from './enums.js';

export const FEEDBACK_SUBJECT_MAX = 120;
export const FEEDBACK_DETAILS_MIN = 10;
export const FEEDBACK_DETAILS_MAX = 2000;

export const FEEDBACK_TYPE_LABELS: Record<FeedbackType, string> = {
  POSITIVE: 'Positive',
  SUGGESTION: 'Suggestion',
  CONCERN: 'Concern',
};

const feedbackFields = {
  date: EntryDate,
  subject: z
    .string()
    .trim()
    .min(3, 'Must be at least 3 characters')
    .max(FEEDBACK_SUBJECT_MAX, `Must be at most ${FEEDBACK_SUBJECT_MAX} characters`),
  type: FeedbackType,
  details: z
    .string()
    .trim()
    .min(FEEDBACK_DETAILS_MIN, `Must be at least ${FEEDBACK_DETAILS_MIN} characters`)
    .max(FEEDBACK_DETAILS_MAX, `Must be at most ${FEEDBACK_DETAILS_MAX} characters`),
};

export const CreateFeedbackRequest = z.strictObject(feedbackFields);
export type CreateFeedbackRequest = z.infer<typeof CreateFeedbackRequest>;

export const UpdateFeedbackRequest = z.strictObject(feedbackFields).partial();
export type UpdateFeedbackRequest = z.infer<typeof UpdateFeedbackRequest>;

export const FeedbackSort = z.enum(['date:desc', 'date:asc', 'createdAt:desc']);
export type FeedbackSort = z.infer<typeof FeedbackSort>;

export const FEEDBACK_SORT_LABELS: Record<FeedbackSort, string> = {
  'date:desc': 'Newest first',
  'date:asc': 'Oldest first',
  'createdAt:desc': 'Recently added',
};

export const FeedbackListQuery = ListQueryBase.extend({
  type: csvEnum(FeedbackType).optional(),
  sort: FeedbackSort.default('date:desc'),
}).refine(fromBeforeTo, FROM_AFTER_TO);
export type FeedbackListQuery = z.output<typeof FeedbackListQuery>;

export const Feedback = z.object({
  id: z.uuid(),
  owner: EntryOwner,
  date: IsoDate,
  subject: z.string(),
  type: FeedbackType,
  details: z.string(),
  createdAt: z.iso.datetime(),
  updatedAt: z.iso.datetime(),
});
export type Feedback = z.infer<typeof Feedback>;

export const FeedbackResponse = z.object({ data: Feedback });
export type FeedbackResponse = z.infer<typeof FeedbackResponse>;

export const FeedbackListResponse = listResponse(Feedback);
export type FeedbackListResponse = z.infer<typeof FeedbackListResponse>;
