import { HttpStatus, Inject, Injectable } from '@nestjs/common';
import { JwtService } from '@nestjs/jwt';
import {
  type ChangePasswordRequest,
  isPasswordSameAsEmail,
  type LoginRequest,
  type PublicUser,
  type SignupRequest,
  type UpdateMeRequest,
} from '@onboarding-diary/shared';
import { ApiException, unauthenticated, validationError } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import { Prisma } from '../generated/prisma/client.js';
import { fromIsoDate, PUBLIC_USER_SELECT, toPublicUser } from '../users/public-user.js';
import type { AccessTokenPayload } from './access-token.guard.js';
import { COMMON_PASSWORDS } from './common-passwords.js';
import { LoginRateLimiter, loginRateLimitKeys } from './login-rate-limiter.js';
import { hashPassword, verifyPassword } from './password.js';
import {
  type IssuedRefreshToken,
  RefreshTokenService,
  type TokenSubject,
} from './refresh-token.service.js';

export interface Session {
  accessToken: string;
  refreshToken: IssuedRefreshToken;
  user: PublicUser;
}

const INVALID_CREDENTIALS = 'Invalid email or password';

function assertAcceptablePassword(password: string, email: string, field: string): void {
  if (isPasswordSameAsEmail(password, email)) {
    throw validationError([{ field, message: 'Must not be the same as your email' }]);
  }
  if (COMMON_PASSWORDS.has(password.toLowerCase())) {
    throw validationError([{ field, message: 'This password is too common; choose another' }]);
  }
}

@Injectable()
export class AuthService {
  // Verified against when the email is unknown, so response time doesn't reveal which emails exist.
  private dummyHash?: Promise<string>;

  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(JwtService) private readonly jwt: JwtService,
    @Inject(RefreshTokenService) private readonly refreshTokens: RefreshTokenService,
    @Inject(LoginRateLimiter) private readonly rateLimiter: LoginRateLimiter,
  ) {}

  async signup(input: SignupRequest): Promise<Session> {
    assertAcceptablePassword(input.password, input.email, 'password');
    const { password, startDate, ...fields } = input;
    try {
      const user = await this.prisma.user.create({
        data: {
          ...fields,
          startDate: fromIsoDate(startDate),
          passwordHash: await hashPassword(password),
        },
        select: { ...PUBLIC_USER_SELECT, tokenVersion: true },
      });
      const { tokenVersion, ...publicUser } = user;
      return await this.startSession(toPublicUser(publicUser), tokenVersion);
    } catch (error) {
      if (error instanceof Prisma.PrismaClientKnownRequestError && error.code === 'P2002') {
        throw new ApiException(HttpStatus.CONFLICT, 'EMAIL_TAKEN', 'Email is already registered', [
          { field: 'email', message: 'An account with this email already exists' },
        ]);
      }
      throw error;
    }
  }

  async login({ email, password }: LoginRequest, ip: string): Promise<Session> {
    const keys = loginRateLimitKeys(email, ip);
    const attemptAt = Date.now();
    if (!this.rateLimiter.tryAttempt(keys, attemptAt)) {
      throw new ApiException(
        HttpStatus.TOO_MANY_REQUESTS,
        'RATE_LIMITED',
        'Too many failed login attempts. Try again in 15 minutes.',
      );
    }

    const user = await this.prisma.user.findUnique({
      where: { email },
      select: { ...PUBLIC_USER_SELECT, passwordHash: true, tokenVersion: true },
    });
    const passwordOk = user
      ? await verifyPassword(user.passwordHash, password)
      : await verifyPassword(await (this.dummyHash ??= hashPassword('dummy')), password);

    if (!user || !passwordOk || !user.isActive) throw unauthenticated(INVALID_CREDENTIALS);
    this.rateLimiter.succeeded(keys, attemptAt);

    const { passwordHash: _, tokenVersion, ...publicUser } = user;
    return this.startSession(toPublicUser(publicUser), tokenVersion);
  }

  async refresh(
    token: string | undefined,
  ): Promise<{ accessToken: string; refreshToken: IssuedRefreshToken }> {
    if (!token) throw unauthenticated('Session expired; please log in again');
    const { user, refreshToken } = await this.refreshTokens.rotate(token);
    return { accessToken: await this.signAccessToken(user), refreshToken };
  }

  async logout(token: string | undefined): Promise<void> {
    if (token) await this.refreshTokens.revoke(token);
  }

  async getMe(userId: string): Promise<PublicUser> {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: PUBLIC_USER_SELECT,
    });
    if (!user) throw unauthenticated();
    return toPublicUser(user);
  }

  async updateMe(userId: string, { startDate, ...fields }: UpdateMeRequest): Promise<PublicUser> {
    const user = await this.prisma.user.update({
      where: { id: userId },
      data: { ...fields, ...(startDate && { startDate: fromIsoDate(startDate) }) },
      select: PUBLIC_USER_SELECT,
    });
    return toPublicUser(user);
  }

  /**
   * Changes the password and signs out every other session: their refresh tokens are deleted and
   * bumping `tokenVersion` invalidates their access tokens. This client gets fresh tokens.
   */
  async changePassword(
    userId: string,
    { currentPassword, newPassword }: ChangePasswordRequest,
  ): Promise<{ accessToken: string; refreshToken: IssuedRefreshToken }> {
    const user = await this.prisma.user.findUniqueOrThrow({
      where: { id: userId },
      select: { email: true, passwordHash: true },
    });
    if (!(await verifyPassword(user.passwordHash, currentPassword))) {
      throw validationError([
        { field: 'currentPassword', message: 'Current password is incorrect' },
      ]);
    }
    assertAcceptablePassword(newPassword, user.email, 'newPassword');

    const passwordHash = await hashPassword(newPassword);
    const { subject, refreshToken } = await this.prisma.$transaction(async (tx) => {
      const subject = await tx.user.update({
        where: { id: userId },
        data: { passwordHash, tokenVersion: { increment: 1 } },
        select: { id: true, role: true, tokenVersion: true },
      });
      await this.refreshTokens.revokeAll(userId, tx);
      return { subject, refreshToken: await this.refreshTokens.issue(userId, tx) };
    });
    return { accessToken: await this.signAccessToken(subject), refreshToken };
  }

  private async startSession(user: PublicUser, tokenVersion: number): Promise<Session> {
    return {
      accessToken: await this.signAccessToken({ id: user.id, role: user.role, tokenVersion }),
      refreshToken: await this.refreshTokens.issue(user.id),
      user,
    };
  }

  private signAccessToken(user: TokenSubject): Promise<string> {
    const payload: AccessTokenPayload = { sub: user.id, role: user.role, ver: user.tokenVersion };
    return this.jwt.signAsync(payload);
  }
}
