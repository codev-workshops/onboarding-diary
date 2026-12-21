import { describe, expect, it } from 'vitest';
import { shiftIsoDate, todayIso } from './dates.js';
import { RecruitListQuery, UpdateUserRequest, UserListQuery } from './users.js';

const MANAGER_ID = '22222222-2222-4222-8222-222222222222';

const fields = (r: { success: boolean; error?: { issues: { path: PropertyKey[] }[] } }) =>
  r.error?.issues.map((i) => i.path.join('.')) ?? [];

describe('UserListQuery', () => {
  it('parses filters, booleans and defaults', () => {
    expect(UserListQuery.parse({ q: '  maya ', role: 'MANAGER,ADMIN', isActive: 'false' })).toEqual(
      {
        q: 'maya',
        role: ['MANAGER', 'ADMIN'],
        isActive: false,
        sort: 'name:asc',
        page: 1,
        pageSize: 20,
      },
    );
    expect(UserListQuery.parse({ q: '', unassigned: 'true' })).toMatchObject({
      q: undefined,
      unassigned: true,
    });
  });

  it('rejects invalid values, unknown params and unassigned with a manager', () => {
    expect(
      fields(
        UserListQuery.safeParse({
          role: 'BOSS',
          isActive: 'yes',
          unassigned: 'false',
          sort: 'email:asc',
          q: 'x'.repeat(51),
          extra: '1',
        }),
      ).sort(),
    ).toEqual(['', 'isActive', 'q', 'role.0', 'sort', 'unassigned']);
    expect(fields(UserListQuery.safeParse({ unassigned: 'true', managerId: MANAGER_ID }))).toEqual([
      'unassigned',
    ]);
  });
});

describe('UpdateUserRequest', () => {
  it('accepts partial edits, clearing the manager, and trims text', () => {
    expect(UpdateUserRequest.parse({ department: ' Sales ', managerId: null })).toEqual({
      department: 'Sales',
      managerId: null,
    });
    expect(UpdateUserRequest.safeParse({ role: 'RECRUIT', managerId: MANAGER_ID }).success).toBe(
      true,
    );
  });

  it('rejects a manager for a non-recruit role, bad dates and unknown fields', () => {
    expect(fields(UpdateUserRequest.safeParse({ role: 'MANAGER', managerId: MANAGER_ID }))).toEqual(
      ['managerId'],
    );
    expect(
      fields(
        UpdateUserRequest.safeParse({
          startDate: shiftIsoDate(todayIso(), { years: 2 }),
          managerId: 'nope',
          email: 'a@b.c',
        }),
      ).sort(),
    ).toEqual(['', 'managerId', 'startDate']);
  });
});

describe('RecruitListQuery', () => {
  it('only accepts search and paging', () => {
    expect(RecruitListQuery.parse({ q: 'nim', page: '2' })).toEqual({
      q: 'nim',
      page: 2,
      pageSize: 20,
    });
    expect(fields(RecruitListQuery.safeParse({ role: 'RECRUIT' }))).toEqual(['']);
  });
});
