import { describe, expect, it } from 'vitest';
import { csvCell, reportFilename } from './report-files.js';

describe('csvCell', () => {
  it('neutralises cells a spreadsheet would run as a formula', () => {
    for (const value of ['=1+1', '+1', '-1', '@SUM(A1)', '\tx', '\rx']) {
      expect(csvCell(value)).toBe(`'${value}`);
    }
    expect(csvCell('Plain = text')).toBe('Plain = text');
    expect(csvCell(null)).toBe('');
  });
});

describe('reportFilename', () => {
  it('slugs the owner name to ASCII', () => {
    expect(reportFilename('Nimal Silva', 'tasks', '2026-12-01', '2026-12-21', 'csv')).toBe(
      'onboarding-nimal-silva-tasks-2026-12-01_2026-12-21.csv',
    );
    expect(reportFilename('  Zoë "O\'Brien" ', 'combined', 'a', 'b', 'zip')).toBe(
      'onboarding-zoe-o-brien-combined-a_b.zip',
    );
    expect(reportFilename('日本', 'issues', 'a', 'b', 'pdf')).toBe(
      'onboarding-user-issues-a_b.pdf',
    );
  });
});
