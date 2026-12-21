import { type CanActivate, type ExecutionContext, Inject, Injectable } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import type { Role } from '@onboarding-diary/shared';
import { forbidden } from '../common/api-exception.js';
import { type AuthenticatedRequest, ROLES_KEY } from './auth-user.js';

/** Global guard (runs after AccessTokenGuard) enforcing `@Roles(...)`. */
@Injectable()
export class RolesGuard implements CanActivate {
  constructor(@Inject(Reflector) private readonly reflector: Reflector) {}

  canActivate(context: ExecutionContext): boolean {
    const roles = this.reflector.getAllAndOverride<Role[] | undefined>(ROLES_KEY, [
      context.getHandler(),
      context.getClass(),
    ]);
    if (!roles?.length) return true;

    const { user } = context.switchToHttp().getRequest<Partial<AuthenticatedRequest>>();
    if (!user || !roles.includes(user.role)) throw forbidden();
    return true;
  }
}
