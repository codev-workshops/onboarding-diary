import type { ExecutionContext } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import type { Role } from '@onboarding-diary/shared';
import { describe, expect, it } from 'vitest';
import { ApiException } from '../common/api-exception.js';
import { RolesGuard } from './roles.guard.js';

function contextFor(roles: Role[] | undefined, role: Role): ExecutionContext {
  const handler = () => undefined;
  if (roles) Reflect.defineMetadata('auth:roles', roles, handler);
  return {
    getHandler: () => handler,
    getClass: () => class {},
    switchToHttp: () => ({ getRequest: () => ({ user: { id: '1', email: 'x@y.io', role } }) }),
  } as unknown as ExecutionContext;
}

describe('RolesGuard', () => {
  const guard = new RolesGuard(new Reflector());

  it('allows routes without @Roles', () => {
    expect(guard.canActivate(contextFor(undefined, 'RECRUIT'))).toBe(true);
  });

  it('allows listed roles', () => {
    expect(guard.canActivate(contextFor(['MANAGER', 'ADMIN'], 'ADMIN'))).toBe(true);
  });

  it('rejects other roles with 403 FORBIDDEN', () => {
    const run = () => guard.canActivate(contextFor(['RECRUIT'], 'MANAGER'));
    expect(run).toThrow(ApiException);
    try {
      run();
    } catch (error) {
      expect((error as ApiException).getStatus()).toBe(403);
      expect((error as ApiException).code).toBe('FORBIDDEN');
    }
  });
});
