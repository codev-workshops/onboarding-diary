import { Inject, Injectable } from '@nestjs/common';
import { earliestEntryDate, toIsoDate } from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { ownerScopeWhere } from '../auth/scope.js';
import { notFound, validationError } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import type { Prisma } from '../generated/prisma/client.js';

/** Shared by every entry type (tasks, issues, feedback, notes): spec §3.3 scope and §8.2 dates. */
@Injectable()
export class EntryScopeService {
  constructor(@Inject(PrismaService) private readonly prisma: PrismaService) {}

  /**
   * `owner` filter for list queries. Recruits always see their own entries (`ownerId` ignored);
   * managers and admins see everyone in scope, or one owner, who must be in scope (else 404).
   */
  async listOwnerWhere(
    caller: AuthUser,
    ownerId?: string,
  ): Promise<{ owner: Prisma.UserWhereInput }> {
    if (caller.role === 'RECRUIT') return { owner: { id: caller.id } };
    if (!ownerId) return { owner: ownerScopeWhere(caller) };

    const owner = await this.prisma.user.findFirst({
      where: { id: ownerId, ...ownerScopeWhere(caller) },
      select: { id: true },
    });
    if (!owner) throw notFound('User not found');
    return { owner: { id: owner.id } };
  }

  /** Entry dates may not be earlier than the owner's start date − 30 days. */
  async assertEntryDateAllowed(ownerId: string, date: string | undefined): Promise<void> {
    if (date === undefined) return;
    const { startDate } = await this.prisma.user.findUniqueOrThrow({
      where: { id: ownerId },
      select: { startDate: true },
    });
    const earliest = earliestEntryDate(toIsoDate(startDate));
    if (date < earliest) {
      throw validationError([{ field: 'date', message: `Must be on or after ${earliest}` }]);
    }
  }
}
