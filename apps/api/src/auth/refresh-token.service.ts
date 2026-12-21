import { createHash, randomBytes } from 'node:crypto';
import { Inject, Injectable } from '@nestjs/common';
import type { Role } from '@onboarding-diary/shared';
import { unauthenticated } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import type { Prisma } from '../generated/prisma/client.js';

export const REFRESH_TOKEN_TTL_MS = 7 * 24 * 60 * 60 * 1000;

export interface IssuedRefreshToken {
  token: string;
  expiresAt: Date;
}

const hashToken = (token: string) => createHash('sha256').update(token).digest('hex');
const invalidSession = () => unauthenticated('Session expired; please log in again');

/** What an access token is signed for. */
export interface TokenSubject {
  id: string;
  role: Role;
  tokenVersion: number;
}

/**
 * Opaque refresh tokens; only their SHA-256 is stored. Each refresh rotates the token and keeps
 * the old row as revoked, so a replay can be detected. Logout and sign-out-everywhere delete rows
 * instead, so a stale cookie from an ended session is just "not found" and revokes nothing else.
 */
@Injectable()
export class RefreshTokenService {
  constructor(@Inject(PrismaService) private readonly prisma: PrismaService) {}

  async issue(
    userId: string,
    db: Prisma.TransactionClient = this.prisma,
  ): Promise<IssuedRefreshToken> {
    const token = randomBytes(32).toString('base64url');
    const expiresAt = new Date(Date.now() + REFRESH_TOKEN_TTL_MS);
    await db.refreshToken.create({ data: { userId, tokenHash: hashToken(token), expiresAt } });
    return { token, expiresAt };
  }

  /**
   * Revokes the presented token and issues a new one. Presenting an already-revoked token means
   * it was stolen or replayed, so every session of that user is revoked.
   */
  async rotate(token: string): Promise<{ user: TokenSubject; refreshToken: IssuedRefreshToken }> {
    const found = await this.prisma.refreshToken.findUnique({
      where: { tokenHash: hashToken(token) },
      include: { user: { select: { id: true, role: true, isActive: true, tokenVersion: true } } },
    });
    if (!found) throw invalidSession();
    if (found.revokedAt) {
      await this.revokeAll(found.userId);
      throw invalidSession();
    }
    if (found.expiresAt <= new Date() || !found.user.isActive) {
      await this.revoke(token);
      throw invalidSession();
    }

    const refreshToken = await this.prisma.$transaction(async (tx) => {
      const { count } = await tx.refreshToken.updateMany({
        where: { id: found.id, revokedAt: null },
        data: { revokedAt: new Date() },
      });
      if (count === 0) throw invalidSession();
      return this.issue(found.userId, tx);
    });
    const { id, role, tokenVersion } = found.user;
    return { user: { id, role, tokenVersion }, refreshToken };
  }

  /** Ends the presented session. A rotated (already revoked) token here is a replay, as in `rotate`. */
  async revoke(token: string): Promise<void> {
    const found = await this.prisma.refreshToken.findUnique({
      where: { tokenHash: hashToken(token) },
      select: { id: true, userId: true, revokedAt: true },
    });
    if (!found) return;
    if (found.revokedAt) await this.revokeAll(found.userId);
    else await this.prisma.refreshToken.deleteMany({ where: { id: found.id } });
  }

  async revokeAll(userId: string, db: Prisma.TransactionClient = this.prisma): Promise<void> {
    await db.refreshToken.deleteMany({ where: { userId } });
  }
}
