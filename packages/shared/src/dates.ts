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
  d.setUTCFullYear(d.getUTCFullYear() + years, d.getUTCMonth() + months, d.getUTCDate() + days);
  return toIsoDate(d);
}
