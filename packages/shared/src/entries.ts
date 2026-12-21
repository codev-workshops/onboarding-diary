import { z } from 'zod';
import { IsoDate, shiftIsoDate, todayIso } from './dates.js';

/** Entries may be dated up to 30 days before the owner's start date (spec §8.2). */
export const ENTRY_DATE_DAYS_BEFORE_START = 30;

export function earliestEntryDate(ownerStartDate: IsoDate): IsoDate {
  return shiftIsoDate(ownerStartDate, { days: -ENTRY_DATE_DAYS_BEFORE_START });
}

// One day of slack so a browser ahead of UTC can log "today".
export const EntryDate = IsoDate.refine(
  (date) => date <= shiftIsoDate(todayIso(), { days: 1 }),
  'Must not be in the future',
);

export const EntryOwner = z.object({ id: z.uuid(), name: z.string() });
export type EntryOwner = z.infer<typeof EntryOwner>;

export const Uuid = z.uuid();

const PositiveInt = (fallback: number, max?: number) =>
  z
    .string()
    .regex(/^\d+$/, 'Must be a whole number')
    .transform(Number)
    .pipe(
      max === undefined
        ? z.number().int().min(1, 'Must be at least 1')
        : z.number().int().min(1, 'Must be at least 1').max(max, `Must be at most ${max}`),
    )
    .default(fallback);

export const DEFAULT_PAGE_SIZE = 20;
export const MAX_PAGE_SIZE = 100;

/** `page` and `pageSize`, shared by every paginated list (spec §8.4). */
export const PAGE_QUERY = {
  page: PositiveInt(1),
  pageSize: PositiveInt(DEFAULT_PAGE_SIZE, MAX_PAGE_SIZE),
};

/** Query parameters every entry list accepts (spec §6.4, §8.4). */
export const ListQueryBase = z.strictObject({
  ownerId: Uuid.optional(),
  from: IsoDate.optional(),
  to: IsoDate.optional(),
  ...PAGE_QUERY,
});

/** `?status=OPEN,IN_PROGRESS` → `['OPEN', 'IN_PROGRESS']`; each value must be in `values`. */
export function csvEnum<T extends z.ZodEnum<Readonly<Record<string, string>>>>(values: T) {
  return z
    .string()
    .transform((s) => [...new Set(s.split(','))])
    .pipe(z.array(values).min(1));
}

export function fromBeforeTo<T extends { from?: string; to?: string }>(v: T): boolean {
  return !v.from || !v.to || v.from <= v.to;
}

export const FROM_AFTER_TO = { path: ['to'], message: 'Must be on or after the start date' };

export function listResponse<T extends z.ZodType>(item: T) {
  return z.object({
    data: z.array(item),
    page: z.number().int(),
    pageSize: z.number().int(),
    total: z.number().int(),
  });
}

/** Trimmed optional text; an empty string clears the field (`null`). */
export function optionalText(max: number) {
  return z
    .string()
    .trim()
    .max(max, `Must be at most ${max} characters`)
    .transform((v) => v || null)
    .nullable();
}
