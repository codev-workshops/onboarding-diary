import { z } from 'zod';

/** Calendar date as `YYYY-MM-DD` (no time, no timezone). */
export const IsoDate = z.iso.date({ error: 'Must be a valid date (YYYY-MM-DD)' });
export type IsoDate = z.infer<typeof IsoDate>;

export function toIsoDate(date: Date): IsoDate {
  return date.toISOString().slice(0, 10);
}

export function todayIso(now: Date = new Date()): IsoDate {
  return toIsoDate(now);
}

export function shiftIsoDate(
  date: IsoDate,
  { days = 0, months = 0, years = 0 }: { days?: number; months?: number; years?: number },
): IsoDate {
  const d = new Date(`${date}T00:00:00Z`);
  const day = d.getUTCDate();
  // Shift month/year from the 1st, then clamp: Aug 31 + 6 months is Feb 28/29, not Mar 3.
  d.setUTCFullYear(d.getUTCFullYear() + years, d.getUTCMonth() + months, 1);
  const lastDay = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + 1, 0)).getUTCDate();
  d.setUTCDate(Math.min(day, lastDay) + days);
  return toIsoDate(d);
}

export const NOT_IN_FUTURE = 'Must not be in the future';

/** Allows one day of slack, so a browser ahead of UTC can pick its local "today". */
export function isNotAfterToday(date: IsoDate): boolean {
  return date <= shiftIsoDate(todayIso(), { days: 1 });
}
