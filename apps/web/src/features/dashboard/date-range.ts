import { type IsoDate, shiftIsoDate } from '@onboarding-diary/shared';

/** Spec §4.2 R5 / §9 decision 6: dashboard (and report) date-range presets. */
export const RANGE_PRESETS = ['all', 'week', '30d', 'custom'] as const;
export type RangePreset = (typeof RANGE_PRESETS)[number];

export const RANGE_LABELS: Record<RangePreset, string> = {
  all: 'All time',
  week: 'This week',
  '30d': 'Last 30 days',
  custom: 'Custom range',
};

export function parsePreset(value: string | null): RangePreset {
  return RANGE_PRESETS.find((p) => p === value) ?? 'all';
}

/** `from`/`to` for a preset; weeks start on Monday. Custom ranges come from the date pickers. */
export function presetRange(
  preset: Exclude<RangePreset, 'custom'>,
  today: IsoDate,
): { from?: IsoDate; to?: IsoDate } {
  switch (preset) {
    case 'all':
      return {};
    case 'week': {
      const daysSinceMonday = (new Date(`${today}T00:00:00Z`).getUTCDay() + 6) % 7;
      return { from: shiftIsoDate(today, { days: -daysSinceMonday }), to: today };
    }
    case '30d':
      return { from: shiftIsoDate(today, { days: -29 }), to: today };
  }
}
