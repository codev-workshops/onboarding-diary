import { describe, expect, it } from 'vitest';
import { todayIso } from './dates.js';
import { CreateIssueRequest, IssueListQuery, ResolveIssueRequest } from './issues.js';

const VALID = {
  date: todayIso(),
  title: 'VPN drops every hour',
  description: 'The VPN disconnects roughly every hour.',
  severity: 'HIGH',
  status: 'OPEN',
} as const;

describe('CreateIssueRequest', () => {
  it('accepts an open issue without notes', () => {
    expect(CreateIssueRequest.parse(VALID)).toEqual(VALID);
  });

  it('requires 10+ characters of resolution notes when resolved', () => {
    const r = CreateIssueRequest.safeParse({
      ...VALID,
      status: 'RESOLVED',
      resolutionNotes: ' fixed ',
    });
    expect(r.error?.issues.map((i) => i.path.join('.'))).toEqual(['resolutionNotes']);
    expect(
      CreateIssueRequest.safeParse({
        ...VALID,
        status: 'RESOLVED',
        resolutionNotes: 'IT replaced the VPN profile.',
      }).success,
    ).toBe(true);
  });

  it('enforces description length', () => {
    expect(CreateIssueRequest.safeParse({ ...VALID, description: 'short' }).success).toBe(false);
  });
});

describe('ResolveIssueRequest', () => {
  it('only accepts RESOLVED with notes', () => {
    expect(
      ResolveIssueRequest.safeParse({ status: 'OPEN', resolutionNotes: 'x'.repeat(20) }).success,
    ).toBe(false);
    expect(
      ResolveIssueRequest.safeParse({ status: 'RESOLVED', resolutionNotes: 'too short' }).success,
    ).toBe(false);
  });
});

describe('IssueListQuery', () => {
  it('parses filters and rejects unknown values', () => {
    expect(
      IssueListQuery.parse({ status: 'OPEN,IN_PROGRESS', severity: 'CRITICAL' }),
    ).toMatchObject({
      status: ['OPEN', 'IN_PROGRESS'],
      severity: ['CRITICAL'],
      sort: 'date:desc',
    });
    expect(IssueListQuery.safeParse({ severity: 'URGENT' }).success).toBe(false);
    expect(IssueListQuery.safeParse({ sort: 'priority:desc' }).success).toBe(false);
  });
});
