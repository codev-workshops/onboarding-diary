import { describe, expect, it } from 'vitest';
import { DashboardQuery, DashboardSummary } from './dashboard.js';
import { shiftIsoDate, todayIso } from './dates.js';

const fields = (r: { success: boolean; error?: { issues: { path: PropertyKey[] }[] } }) =>
  r.error?.issues.map((i) => i.path.join('.')) ?? [];

describe('DashboardQuery', () => {
  it('defaults to all time and accepts a range up to today', () => {
    expect(DashboardQuery.parse({})).toEqual({});
    const today = todayIso();
    const from = shiftIsoDate(today, { days: -29 });
    expect(DashboardQuery.parse({ from, to: today })).toEqual({ from, to: today });
  });

  it('rejects reversed or future ranges, bad owners and unknown params', () => {
    const today = todayIso();
    expect(
      fields(DashboardQuery.safeParse({ from: today, to: shiftIsoDate(today, { days: -1 }) })),
    ).toEqual(['to']);
    expect(fields(DashboardQuery.safeParse({ to: shiftIsoDate(today, { days: 2 }) }))).toEqual([
      'to',
    ]);
    expect(fields(DashboardQuery.safeParse({ ownerId: 'nope', page: '1' })).sort()).toEqual([
      '',
      'ownerId',
    ]);
  });
});

describe('DashboardSummary', () => {
  it('requires every severity in the open-issue breakdown', () => {
    const summary = {
      counts: { tasks: 0, issues: 0, feedback: 0, notes: 0 },
      taskCompletion: { done: 0, total: 0, pct: 0 },
      openIssues: { total: 0, bySeverity: { LOW: 0, MEDIUM: 0, HIGH: 0, CRITICAL: 0 } },
      recent: [],
    };
    expect(DashboardSummary.safeParse(summary).success).toBe(true);
    const partial = { ...summary, openIssues: { total: 0, bySeverity: { LOW: 0 } } };
    expect(DashboardSummary.safeParse(partial).success).toBe(false);
  });
});
