import { z } from 'zod';
import { IsoDate } from './dates.js';
import {
  EntryDate,
  EntryOwner,
  FROM_AFTER_TO,
  fromBeforeTo,
  ListQueryBase,
  listResponse,
} from './entries.js';

export const NOTE_TITLE_MAX = 120;
export const NOTE_CONTENT_MAX = 10_000;
export const NOTE_TAGS_MAX = 10;
export const NOTE_TAG_MAX = 30;
/** `q` and `tag` list filters (spec §8.4). */
export const NOTE_SEARCH_MAX = 50;

export const NOTE_TAG_PATTERN = /^[a-z0-9-]+$/;

export const NoteTag = z
  .string()
  .trim()
  .min(1, 'Tags must not be empty')
  .max(NOTE_TAG_MAX, `Tags must be at most ${NOTE_TAG_MAX} characters`)
  .regex(NOTE_TAG_PATTERN, 'Use lowercase letters, numbers and hyphens');

export const NoteTags = z
  .array(NoteTag)
  .max(NOTE_TAGS_MAX, `At most ${NOTE_TAGS_MAX} tags`)
  .refine((tags) => new Set(tags).size === tags.length, 'Tags must be unique');

const noteFields = {
  date: EntryDate,
  title: z
    .string()
    .trim()
    .min(1, 'Required')
    .max(NOTE_TITLE_MAX, `Must be at most ${NOTE_TITLE_MAX} characters`),
  content: z
    .string()
    .trim()
    .min(1, 'Required')
    .max(NOTE_CONTENT_MAX, `Must be at most ${NOTE_CONTENT_MAX.toLocaleString('en')} characters`),
  tags: NoteTags,
};

export const CreateNoteRequest = z.strictObject(noteFields);
export type CreateNoteRequest = z.infer<typeof CreateNoteRequest>;

export const UpdateNoteRequest = z.strictObject(noteFields).partial();
export type UpdateNoteRequest = z.infer<typeof UpdateNoteRequest>;

export const NoteSort = z.enum(['date:desc', 'date:asc', 'createdAt:desc']);
export type NoteSort = z.infer<typeof NoteSort>;

export const NOTE_SORT_LABELS: Record<NoteSort, string> = {
  'date:desc': 'Newest first',
  'date:asc': 'Oldest first',
  'createdAt:desc': 'Recently added',
};

const SearchText = z
  .string()
  .trim()
  .min(1, 'Must not be empty')
  .max(NOTE_SEARCH_MAX, `Must be at most ${NOTE_SEARCH_MAX} characters`);

export const NoteListQuery = ListQueryBase.extend({
  tag: SearchText.optional(),
  q: SearchText.optional(),
  sort: NoteSort.default('date:desc'),
}).refine(fromBeforeTo, FROM_AFTER_TO);
export type NoteListQuery = z.output<typeof NoteListQuery>;

export const Note = z.object({
  id: z.uuid(),
  owner: EntryOwner,
  date: IsoDate,
  title: z.string(),
  content: z.string(),
  tags: z.array(z.string()),
  createdAt: z.iso.datetime(),
  updatedAt: z.iso.datetime(),
});
export type Note = z.infer<typeof Note>;

export const NoteResponse = z.object({ data: Note });
export type NoteResponse = z.infer<typeof NoteResponse>;

export const NoteListResponse = listResponse(Note);
export type NoteListResponse = z.infer<typeof NoteListResponse>;
