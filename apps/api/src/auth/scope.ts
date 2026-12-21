import type { Prisma } from '../generated/prisma/client.js';
import type { AuthUser } from './auth-user.js';

export interface ScopeOwner {
  id: string;
  managerId: string | null;
}

/**
 * Spec §3.3: an owner's data is in scope for the caller when the caller is the owner, the
 * owner's manager, or an admin. Out-of-scope reads must answer 404, never 403.
 */
export function isOwnerInScope(caller: AuthUser, owner: ScopeOwner): boolean {
  return (
    caller.id === owner.id ||
    (caller.role === 'MANAGER' && owner.managerId === caller.id) ||
    caller.role === 'ADMIN'
  );
}

/** Prisma filter on `User` matching exactly the owners in scope for the caller. */
export function ownerScopeWhere(caller: AuthUser): Prisma.UserWhereInput {
  switch (caller.role) {
    case 'ADMIN':
      return {};
    case 'MANAGER':
      return { OR: [{ id: caller.id }, { managerId: caller.id }] };
    case 'RECRUIT':
      return { id: caller.id };
  }
}
