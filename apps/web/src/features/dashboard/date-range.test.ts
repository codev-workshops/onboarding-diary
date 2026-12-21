import { describe, expect, it } from 'vitest';
import { parsePreset, presetRange } from './date-range';

describe('presetRange', () => {
  it('starts weeks on Monday and counts 30 days including today', () => {
    // 2026-12-21 is a Monday, 2026-12-27 a Sunday.
    expect(presetRange('week', '2026-12-21')).toEqual({ from: '2026-12-21', to: '2026-12-21' });
    expect(presetRange('week', '2026-12-27')).toEqual({ from: '2026-12-21', to: '2026-12-27' });
    expect(presetRange('30d', '2026-12-21')).toEqual({ from: '2026-11-22', to: '2026-12-21' });
    expect(presetRange('all', '2026-12-21')).toEqual({});
  });

  it('falls back to all time for unknown presets', () => {
    expect(parsePreset('30d')).toBe('30d');
    expect(parsePreset('forever')).toBe('all');
    expect(parsePreset(null)).toBe('all');
  });
});
