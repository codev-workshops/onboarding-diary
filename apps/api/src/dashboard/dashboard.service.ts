import { Inject, Injectable } from '@nestjs/common';
import type { Prisma } from '../generated/prisma/client.js';
import {
  DASHBOARD_RECENT_LIMIT,
  type DashboardQuery,
  type DashboardSummary,
  type IssueSeverity,
  IssueSeverity as IssueSeverityEnum,
  type RecentEntry,
  toIsoDate,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { PrismaService } from '../database/prisma.service.js';
import { EntryScopeService } from '../entries/entry-scope.service.js';
import { fromIsoDate } from '../users/public-user.js';

const RECENT_ORDER = [{ date: 'desc' }, { createdAt: 'desc' }, { id: 'asc' }] as const;
const RECENT_SELECT = {
  id: true,
  date: true,
  createdAt: true,
  owner: { select: { id: true, name: true } },
} as const;

interface RecentRow {
  id: string;
  date: Date;
  createdAt: Date;
  owner: { id: string; name: string };
}

/** Spec §4.2 R5, §4.3 M3, §6.5: counts, task progress, open issues and recent entries. */
@Injectable()
export class DashboardService {
  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(EntryScopeService) private readonly scope: EntryScopeService,
  ) {}

  async summary(
    caller: AuthUser,
    { ownerId, from, to }: DashboardQuery,
  ): Promise<DashboardSummary> {
    const { owner } = await this.scope.listOwnerWhere(caller, ownerId);
    const where = entryWhere(owner, from, to);
    const recent = { where, orderBy: [...RECENT_ORDER], take: DASHBOARD_RECENT_LIMIT };

    const [totals, recentTasks, recentIssues, recentFeedback, recentNotes] = await Promise.all([
      this.totals(where),
      this.prisma.taskEntry.findMany({ ...recent, select: { ...RECENT_SELECT, title: true } }),
      this.prisma.issueEntry.findMany({ ...recent, select: { ...RECENT_SELECT, title: true } }),
      this.prisma.feedbackNote.findMany({ ...recent, select: { ...RECENT_SELECT, subject: true } }),
      this.prisma.additionalNote.findMany({ ...recent, select: { ...RECENT_SELECT, title: true } }),
    ]);

    return {
      ...totals,
      recent: [
        ...recentTasks.map((r) => ({ ...r, type: 'task' as const })),
        ...recentIssues.map((r) => ({ ...r, type: 'issue' as const })),
        ...recentFeedback.map(({ subject, ...r }) => ({
          ...r,
          title: subject,
          type: 'feedback' as const,
        })),
        ...recentNotes.map((r) => ({ ...r, type: 'note' as const })),
      ]
        .sort(byRecency)
        .slice(0, DASHBOARD_RECENT_LIMIT)
        .map(({ type, id, date, title, owner }): RecentEntry => ({
          type,
          id,
          date: toIsoDate(date),
          title,
          owner,
        })),
    };
  }

  /** Counts, task completion and open issues for the entries matching `where` (also in reports). */
  async totals(where: EntryWhere): Promise<Omit<DashboardSummary, 'recent'>> {
    const [tasks, issues, feedback, notes, open] = await Promise.all([
      this.prisma.taskEntry.groupBy({ by: ['status'], where, _count: { _all: true } }),
      this.prisma.issueEntry.count({ where }),
      this.prisma.feedbackNote.count({ where }),
      this.prisma.additionalNote.count({ where }),
      this.prisma.issueEntry.groupBy({
        by: ['severity'],
        where: { ...where, status: { not: 'RESOLVED' } },
        _count: { _all: true },
      }),
    ]);

    const totalTasks = tasks.reduce((sum, t) => sum + t._count._all, 0);
    const done = tasks.find((t) => t.status === 'DONE')?._count._all ?? 0;
    const bySeverity = Object.fromEntries(
      IssueSeverityEnum.options.map((s) => [
        s,
        open.find((o) => o.severity === s)?._count._all ?? 0,
      ]),
    ) as Record<IssueSeverity, number>;

    return {
      counts: { tasks: totalTasks, issues, feedback, notes },
      taskCompletion: {
        done,
        total: totalTasks,
        pct: totalTasks ? Math.round((done / totalTasks) * 1000) / 10 : 0,
      },
      openIssues: { total: open.reduce((sum, o) => sum + o._count._all, 0), bySeverity },
    };
  }
}

export interface EntryWhere {
  owner: Prisma.UserWhereInput;
  date?: { gte?: Date; lte?: Date };
}

/** Entries of `owner` dated within `from`–`to` (either may be open-ended). */
export function entryWhere(owner: Prisma.UserWhereInput, from?: string, to?: string): EntryWhere {
  return {
    owner,
    ...((from || to) && {
      date: { ...(from && { gte: fromIsoDate(from) }), ...(to && { lte: fromIsoDate(to) }) },
    }),
  };
}

/** Same order as each entry list's `date:desc`: newest date, then newest created, then id. */
function byRecency(a: RecentRow, b: RecentRow): number {
  return (
    b.date.getTime() - a.date.getTime() ||
    b.createdAt.getTime() - a.createdAt.getTime() ||
    a.id.localeCompare(b.id)
  );
}
