import { type IsoDate, rangeDays, REPORT_MAX_DAYS, shiftIsoDate } from '@onboarding-diary/shared';
import { presetRange, type RangePreset } from '../dashboard/date-range';

/**
 * Spec §7 flow 8.1: the dashboard presets, except that All time is the owner's start date to
 * today, capped at the last 366 days.
 */
export function reportRange(
  preset: Exclude<RangePreset, 'custom'>,
  today: IsoDate,
  startDate: IsoDate,
): { from: IsoDate; to: IsoDate } {
  if (preset !== 'all') return presetRange(preset, today) as { from: IsoDate; to: IsoDate };
  const earliest = shiftIsoDate(today, { days: 1 - REPORT_MAX_DAYS });
  const from = startDate > today ? today : startDate < earliest ? earliest : startDate;
  return { from, to: today };
}

export function rangeError(from?: string, to?: string): string | undefined {
  if (!from || !to) return undefined;
  if (from > to) return 'Must be on or after the start date';
  if (rangeDays(from, to) > REPORT_MAX_DAYS) return `Range must be at most ${REPORT_MAX_DAYS} days`;
  return undefined;
}
