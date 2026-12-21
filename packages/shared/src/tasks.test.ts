import { describe, expect, it } from 'vitest';
import { shiftIsoDate, todayIso } from './dates.js';
import { CreateTaskRequest, TaskListQuery, UpdateTaskRequest } from './tasks.js';

const VALID = {
  date: todayIso(),
  title: 'Set up laptop',
  category: 'SETUP',
  status: 'TODO',
  priority: 'MEDIUM',
} as const;

const fields = (r: { success: boolean; error?: { issues: { path: PropertyKey[] }[] } }) =>
  r.error?.issues.map((i) => i.path.join('.')) ?? [];

describe('CreateTaskRequest', () => {
  it('trims text and turns an empty description into null', () => {
    expect(
      CreateTaskRequest.parse({ ...VALID, title: '  Set up laptop ', description: '   ' }),
    ).toEqual({ ...VALID, description: null });
  });

  it('enforces title length, enum values, future dates and unknown fields', () => {
    const r = CreateTaskRequest.safeParse({
      ...VALID,
      title: 'ab',
      category: 'GAMING',
      date: shiftIsoDate(todayIso(), { days: 2 }),
      ownerId: 'x',
    });
    expect(fields(r).sort()).toEqual(['', 'category', 'date', 'title']);
  });

  it('accepts tomorrow (timezone slack) and a 2000-character description', () => {
    expect(
      CreateTaskRequest.safeParse({
        ...VALID,
        date: shiftIsoDate(todayIso(), { days: 1 }),
        description: 'x'.repeat(2000),
      }).success,
    ).toBe(true);
    expect(CreateTaskRequest.safeParse({ ...VALID, description: 'x'.repeat(2001) }).success).toBe(
      false,
    );
  });

  it('allows partial updates', () => {
    expect(UpdateTaskRequest.parse({ status: 'DONE' })).toEqual({ status: 'DONE' });
  });
});

describe('TaskListQuery', () => {
  it('applies defaults', () => {
    expect(TaskListQuery.parse({})).toEqual({ page: 1, pageSize: 20, sort: 'date:desc' });
  });

  it('parses comma-separated enum filters and numbers', () => {
    expect(
      TaskListQuery.parse({ status: 'TODO,IN_PROGRESS,TODO', page: '3', pageSize: '50' }),
    ).toMatchObject({ status: ['TODO', 'IN_PROGRESS'], page: 3, pageSize: 50 });
  });

  it.each([
    [{ status: 'TODO,NOPE' }, 'status'],
    [{ pageSize: '101' }, 'pageSize'],
    [{ page: '0' }, 'page'],
    [{ page: '1.5' }, 'page'],
    [{ sort: 'title:asc' }, 'sort'],
    [{ from: '2026-02-01', to: '2026-01-01' }, 'to'],
    [{ ownerId: 'not-a-uuid' }, 'ownerId'],
    [{ colour: 'red' }, ''],
  ])('rejects %o on %s', (query, field) => {
    const paths = fields(TaskListQuery.safeParse(query));
    expect(paths.some((p) => p === field || p.startsWith(`${field}.`))).toBe(true);
  });
});
