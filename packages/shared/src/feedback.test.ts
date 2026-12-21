import { describe, expect, it } from 'vitest';
import { shiftIsoDate, todayIso } from './dates.js';
import { CreateFeedbackRequest, FeedbackListQuery, UpdateFeedbackRequest } from './feedback.js';

const VALID = {
  date: todayIso(),
  subject: 'Buddy system',
  type: 'POSITIVE',
  details: 'Having a buddy helped a lot.',
} as const;

const fields = (r: { success: boolean; error?: { issues: { path: PropertyKey[] }[] } }) =>
  r.error?.issues.map((i) => i.path.join('.')) ?? [];

describe('CreateFeedbackRequest', () => {
  it('trims text', () => {
    expect(
      CreateFeedbackRequest.parse({
        ...VALID,
        subject: ' Buddy system ',
        details: ` ${VALID.details}\n`,
      }),
    ).toEqual(VALID);
  });

  it('enforces lengths, the type, future dates and unknown fields', () => {
    const r = CreateFeedbackRequest.safeParse({
      ...VALID,
      subject: 'ab',
      details: 'too short',
      type: 'NEUTRAL',
      date: shiftIsoDate(todayIso(), { days: 2 }),
      ownerId: 'x',
    });
    expect(fields(r).sort()).toEqual(['', 'date', 'details', 'subject', 'type']);
  });

  it('accepts details of exactly 10 and 2000 characters', () => {
    for (const details of ['x'.repeat(10), 'x'.repeat(2000)]) {
      expect(CreateFeedbackRequest.safeParse({ ...VALID, details }).success).toBe(true);
    }
    expect(CreateFeedbackRequest.safeParse({ ...VALID, details: 'x'.repeat(2001) }).success).toBe(
      false,
    );
  });

  it('allows partial updates', () => {
    expect(UpdateFeedbackRequest.parse({ type: 'CONCERN' })).toEqual({ type: 'CONCERN' });
  });
});

describe('FeedbackListQuery', () => {
  it('applies defaults and parses comma-separated types', () => {
    expect(FeedbackListQuery.parse({})).toEqual({ page: 1, pageSize: 20, sort: 'date:desc' });
    expect(FeedbackListQuery.parse({ type: 'POSITIVE,CONCERN' })).toMatchObject({
      type: ['POSITIVE', 'CONCERN'],
    });
  });

  it.each([
    [{ type: 'NEUTRAL' }, 'type'],
    [{ sort: 'priority:desc' }, 'sort'],
    [{ from: '2026-02-01', to: '2026-01-01' }, 'to'],
    [{ category: 'SETUP' }, ''],
  ])('rejects %o on %s', (query, field) => {
    const paths = fields(FeedbackListQuery.safeParse(query));
    expect(paths.some((p) => p === field || p.startsWith(`${field}.`))).toBe(true);
  });
});
