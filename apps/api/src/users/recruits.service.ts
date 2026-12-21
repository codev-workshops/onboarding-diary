import { Inject, Injectable } from '@nestjs/common';
import {
  type RecruitListQuery,
  type RecruitListResponse,
  type RecruitSummary,
  todayIso,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { notFound } from '../common/api-exception.js';
import { escapeLike } from '../common/escape-like.js';
import { PrismaService } from '../database/prisma.service.js';
import type { Prisma } from '../generated/prisma/client.js';
import {
  fromIsoDate,
  PUBLIC_USER_SELECT,
  type PublicUserRow,
  toPublicUser,
} from './public-user.js';

const DAY_MS = 24 * 60 * 60 * 1000;

/** Spec §4.3 M1 / §6.3: recruit summaries for managers (assigned recruits) and admins. */
@Injectable()
export class RecruitsService {
  constructor(@Inject(PrismaService) private readonly prisma: PrismaService) {}

  async list(
    caller: AuthUser,
    { q, page, pageSize }: RecruitListQuery,
  ): Promise<RecruitListResponse> {
    const where: Prisma.UserWhereInput = {
      role: 'RECRUIT',
      ...(caller.role === 'MANAGER' && { managerId: caller.id }),
      ...(q && { name: { contains: escapeLike(q), mode: 'insensitive' } }),
    };
    const [total, rows] = await this.prisma.$transaction([
      this.prisma.user.count({ where }),
      this.prisma.user.findMany({
        where,
        select: PUBLIC_USER_SELECT,
        orderBy: [{ name: 'asc' }, { id: 'asc' }],
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
    ]);
    return { data: await this.summarise(rows), page, pageSize, total };
  }

  /**
   * A manager sees only their assigned recruits. An admin may open anyone, so the entries of a
   * recruit later promoted to manager or admin stay viewable (spec §4.5).
   */
  async get(caller: AuthUser, id: string): Promise<RecruitSummary> {
    const row = await this.prisma.user.findFirst({
      where: { id, ...(caller.role === 'MANAGER' && { role: 'RECRUIT', managerId: caller.id }) },
      select: PUBLIC_USER_SELECT,
    });
    if (!row) throw notFound('Recruit not found');
    const [summary] = await this.summarise([row]);
    return summary!;
  }

  private async summarise(rows: PublicUserRow[]): Promise<RecruitSummary[]> {
    if (rows.length === 0) return [];
    const where = { ownerId: { in: rows.map((r) => r.id) } };
    const lastUpdate = { by: 'ownerId', where, _max: { updatedAt: true } } as const;
    const [tasks, openIssues, ...latest] = await Promise.all([
      this.prisma.taskEntry.groupBy({ by: ['ownerId', 'status'], where, _count: { _all: true } }),
      this.prisma.issueEntry.groupBy({
        by: ['ownerId'],
        where: { ...where, status: { not: 'RESOLVED' } },
        _count: { _all: true },
      }),
      this.prisma.taskEntry.groupBy(lastUpdate),
      this.prisma.issueEntry.groupBy(lastUpdate),
      this.prisma.feedbackNote.groupBy(lastUpdate),
      this.prisma.additionalNote.groupBy(lastUpdate),
    ]);
    const today = fromIsoDate(todayIso()).getTime();

    return rows.map((row) => {
      const own = tasks.filter((t) => t.ownerId === row.id);
      const total = own.reduce((sum, t) => sum + t._count._all, 0);
      const done = own.find((t) => t.status === 'DONE')?._count._all ?? 0;
      const lastActivity = latest
        .flat()
        .flatMap((g) => (g.ownerId === row.id && g._max?.updatedAt ? [g._max.updatedAt] : []))
        .map((d) => d.getTime());
      return {
        ...toPublicUser(row),
        daysSinceStart: Math.round((today - row.startDate.getTime()) / DAY_MS),
        taskCompletion: { done, total, pct: total ? Math.round((done / total) * 100) : 0 },
        openIssues: openIssues.find((i) => i.ownerId === row.id)?._count._all ?? 0,
        lastActivityAt: lastActivity.length
          ? new Date(Math.max(...lastActivity)).toISOString()
          : null,
      };
    });
  }
}
