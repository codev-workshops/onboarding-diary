import { type CanActivate, type ExecutionContext, Inject, Injectable } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { JwtService } from '@nestjs/jwt';
import type { Role } from '@onboarding-diary/shared';
import type { Request } from 'express';
import { unauthenticated } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import { type AuthUser, IS_PUBLIC_KEY } from './auth-user.js';

export interface AccessTokenPayload {
  sub: string;
  role: Role;
  /** `User.tokenVersion` at signing time. */
  ver: number;
}

/**
 * Global guard: every route needs a valid `Authorization: Bearer <accessToken>` unless marked
 * `@Public()`. The user is re-read on each request so deactivation, role changes and password
 * changes (via `tokenVersion`) apply at once.
 */
@Injectable()
export class AccessTokenGuard implements CanActivate {
  constructor(
    @Inject(Reflector) private readonly reflector: Reflector,
    @Inject(JwtService) private readonly jwt: JwtService,
    @Inject(PrismaService) private readonly prisma: PrismaService,
  ) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const isPublic = this.reflector.getAllAndOverride<boolean | undefined>(IS_PUBLIC_KEY, [
      context.getHandler(),
      context.getClass(),
    ]);
    if (isPublic) return true;

    const request = context.switchToHttp().getRequest<Request & { user?: AuthUser }>();
    const [scheme, token] = request.headers.authorization?.split(' ') ?? [];
    if (scheme !== 'Bearer' || !token) throw unauthenticated();

    let payload: AccessTokenPayload;
    try {
      payload = await this.jwt.verifyAsync<AccessTokenPayload>(token);
    } catch {
      throw unauthenticated('Access token is invalid or expired');
    }

    const user = await this.prisma.user.findUnique({
      where: { id: payload.sub },
      select: { id: true, email: true, role: true, isActive: true, tokenVersion: true },
    });
    if (!user?.isActive || user.tokenVersion !== payload.ver)
      throw unauthenticated('Access token is invalid or expired');

    request.user = { id: user.id, email: user.email, role: user.role };
    return true;
  }
}
