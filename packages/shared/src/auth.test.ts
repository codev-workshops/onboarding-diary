import { describe, expect, it } from 'vitest';
import { ChangePasswordRequest, SignupRequest, UpdateMeRequest } from './auth.js';
import { shiftIsoDate, todayIso } from './dates.js';

const valid = {
  name: ' Ada Lovelace ',
  email: ' Ada@Example.COM ',
  password: 'correct-horse-battery',
  department: 'Engineering',
  startDate: todayIso(),
};

const fieldErrors = (result: { success: boolean; error?: { issues: { path: PropertyKey[] }[] } }) =>
  result.error?.issues.map((i) => i.path.join('.')) ?? [];

describe('SignupRequest', () => {
  it('trims strings and lowercases the email', () => {
    expect(SignupRequest.parse(valid)).toMatchObject({
      name: 'Ada Lovelace',
      email: 'ada@example.com',
    });
  });

  it('rejects unknown fields such as role', () => {
    const result = SignupRequest.safeParse({ ...valid, role: 'ADMIN' });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]).toMatchObject({ code: 'unrecognized_keys', keys: ['role'] });
  });

  it.each([
    ['password', { password: 'short' }],
    ['password', { password: 'x'.repeat(129) }],
    ['password', { email: 'same-as-pass@x.io', password: 'Same-As-Pass@x.io' }],
    ['email', { email: 'not-an-email' }],
    ['department', { department: 'X' }],
    ['name', { name: '   ' }],
    ['startDate', { startDate: '2026-02-30' }],
    ['startDate', { startDate: shiftIsoDate(todayIso(), { years: -1, days: -2 }) }],
    ['startDate', { startDate: shiftIsoDate(todayIso(), { months: 6, days: 2 }) }],
  ])('rejects an invalid %s', (field, override) => {
    expect(fieldErrors(SignupRequest.safeParse({ ...valid, ...override }))).toContain(field);
  });

  it('accepts start dates at the edges of the allowed range', () => {
    for (const startDate of [
      shiftIsoDate(todayIso(), { years: -1 }),
      shiftIsoDate(todayIso(), { months: 6 }),
    ]) {
      expect(SignupRequest.safeParse({ ...valid, startDate }).success).toBe(true);
    }
  });
});

describe('UpdateMeRequest', () => {
  it('rejects read-only fields', () => {
    expect(UpdateMeRequest.safeParse({ email: 'x@y.io' }).success).toBe(false);
    expect(UpdateMeRequest.safeParse({ role: 'ADMIN' }).success).toBe(false);
  });
});

describe('ChangePasswordRequest', () => {
  it('requires the new password to differ', () => {
    const result = ChangePasswordRequest.safeParse({
      currentPassword: 'correct-horse-battery',
      newPassword: 'correct-horse-battery',
    });
    expect(fieldErrors(result)).toEqual(['newPassword']);
  });
});

describe('shiftIsoDate', () => {
  it('handles month and leap-year boundaries', () => {
    expect(shiftIsoDate('2024-02-29', { years: -1 })).toBe('2023-02-28');
    expect(shiftIsoDate('2026-08-31', { months: 6 })).toBe('2027-02-28');
    expect(shiftIsoDate('2026-08-31', { months: 6, days: 1 })).toBe('2027-03-01');
    expect(shiftIsoDate('2027-08-31', { months: 6 })).toBe('2028-02-29');
    expect(shiftIsoDate('2026-01-31', { months: -2 })).toBe('2025-11-30');
    expect(shiftIsoDate('2026-12-31', { days: 1 })).toBe('2027-01-01');
  });
});
