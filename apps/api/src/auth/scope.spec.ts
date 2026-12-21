import { describe, expect, it } from 'vitest';
import type { AuthUser } from './auth-user.js';
import { isOwnerInScope, ownerScopeWhere } from './scope.js';

const admin: AuthUser = { id: 'admin', email: 'a@x.io', role: 'ADMIN' };
const manager: AuthUser = { id: 'manager', email: 'm@x.io', role: 'MANAGER' };
const recruit: AuthUser = { id: 'recruit', email: 'r@x.io', role: 'RECRUIT' };

const ownRecruit = { id: 'recruit', managerId: 'manager' };
const otherRecruit = { id: 'other', managerId: 'other-manager' };
const unassigned = { id: 'unassigned', managerId: null };

describe('isOwnerInScope', () => {
  it.each([
    [recruit, ownRecruit, true],
    [recruit, otherRecruit, false],
    [manager, ownRecruit, true],
    [manager, otherRecruit, false],
    [manager, unassigned, false],
    [manager, { id: 'manager', managerId: null }, true],
    [admin, otherRecruit, true],
    [admin, unassigned, true],
  ])('%#: %o → %o is %s', (caller, owner, expected) => {
    expect(isOwnerInScope(caller, owner)).toBe(expected);
  });

  it('does not let a recruit see entries of a recruit they happen to "manage"', () => {
    expect(isOwnerInScope(recruit, { id: 'x', managerId: recruit.id })).toBe(false);
  });
});

describe('ownerScopeWhere', () => {
  it('returns the matching Prisma filter per role', () => {
    expect(ownerScopeWhere(admin)).toEqual({});
    expect(ownerScopeWhere(manager)).toEqual({
      OR: [{ id: 'manager' }, { managerId: 'manager' }],
    });
    expect(ownerScopeWhere(recruit)).toEqual({ id: 'recruit' });
  });
});
