import type { IsoDate } from '@onboarding-diary/shared';

/** Today as `YYYY-MM-DD` in the browser's timezone (the spec's meaning of "today"). */
export function localTodayIso(now: Date = new Date()): IsoDate {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}
