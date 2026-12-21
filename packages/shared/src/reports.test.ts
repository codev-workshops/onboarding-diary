import { describe, expect, it } from 'vitest';
import { shiftIsoDate, todayIso } from './dates.js';
import { rangeDays, ReportQuery, reportSections } from './reports.js';

const fields = (r: { success: boolean; error?: { issues: { path: PropertyKey[] }[] } }) =>
  r.error?.issues.map((i) => i.path.join('.')) ?? [];

describe('ReportQuery', () => {
  const to = todayIso();
  const base = { from: shiftIsoDate(to, { days: -6 }), to, type: 'combined', format: 'pdf' };

  it('parses a query, defaulting includeNotes to false', () => {
    expect(ReportQuery.parse(base)).toEqual({ ...base, includeNotes: false });
    expect(ReportQuery.parse({ ...base, includeNotes: 'true' }).includeNotes).toBe(true);
  });

  it('caps the range at 366 days and rejects notes outside combined reports', () => {
    const from = (days: number) => shiftIsoDate(to, { days: -days });
    expect(fields(ReportQuery.safeParse({ ...base, from: from(365) }))).toEqual([]);
    expect(fields(ReportQuery.safeParse({ ...base, from: from(366) }))).toEqual(['to']);
    expect(fields(ReportQuery.safeParse({ ...base, type: 'tasks', includeNotes: 'true' }))).toEqual(
      ['includeNotes'],
    );
    expect(fields(ReportQuery.safeParse({ type: 'tasks', format: 'json' })).sort()).toEqual([
      'from',
      'to',
    ]);
  });
});

describe('report helpers', () => {
  it('counts both ends of a range', () => {
    expect(rangeDays('2026-12-01', '2026-12-01')).toBe(1);
    expect(rangeDays('2025-12-21', '2026-12-21')).toBe(366);
  });

  it('lists the sections of each report type', () => {
    expect(reportSections('issues', false)).toEqual(['issues']);
    expect(reportSections('combined', false)).toEqual(['tasks', 'issues', 'feedback']);
    expect(reportSections('combined', true)).toEqual(['tasks', 'issues', 'feedback', 'notes']);
  });
});
