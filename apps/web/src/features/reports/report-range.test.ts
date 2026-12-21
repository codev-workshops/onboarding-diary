import { describe, expect, it } from 'vitest';
import { rangeError, reportRange } from './report-range';

describe('reportRange', () => {
  it('resolves All time to the start date, within the last 366 days', () => {
    expect(reportRange('all', '2026-12-21', '2026-11-01')).toEqual({
      from: '2026-11-01',
      to: '2026-12-21',
    });
    expect(reportRange('all', '2026-12-21', '2024-01-01')).toEqual({
      from: '2025-12-21',
      to: '2026-12-21',
    });
    expect(reportRange('all', '2026-12-21', '2027-01-05')).toEqual({
      from: '2026-12-21',
      to: '2026-12-21',
    });
    expect(reportRange('30d', '2026-12-21', '2026-12-20')).toEqual({
      from: '2026-11-22',
      to: '2026-12-21',
    });
  });

  it('flags reversed and over-long custom ranges', () => {
    expect(rangeError('2026-12-02', '2026-12-01')).toBe('Must be on or after the start date');
    expect(rangeError('2025-12-20', '2026-12-21')).toBe('Range must be at most 366 days');
    expect(rangeError('2025-12-21', '2026-12-21')).toBeUndefined();
    expect(rangeError(undefined, '2026-12-21')).toBeUndefined();
  });
});
