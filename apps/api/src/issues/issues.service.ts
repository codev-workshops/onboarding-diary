import { HttpStatus, Inject, Injectable } from '@nestjs/common';
import {
  type CreateIssueRequest,
  hasValidResolution,
  type Issue,
  type IssueListQuery,
  type IssueListResponse,
  type IssueSort,
  RESOLUTION_NOTES_REQUIRED,
  toIsoDate,
  type UpdateIssueRequest,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { ownerScopeWhere } from '../auth/scope.js';
import { ApiException, notFound, validationError } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import { EntryScopeService } from '../entries/entry-scope.service.js';
import type { Prisma } from '../generated/prisma/client.js';
import { fromIsoDate } from '../users/public-user.js';

export const ISSUE_SELECT = {
  id: true,
  date: true,
  title: true,
  description: true,
  severity: true,
  status: true,
  resolutionNotes: true,
  resolvedAt: true,
  createdAt: true,
  updatedAt: true,
  owner: { select: { id: true, name: true } },
} as const satisfies Prisma.IssueEntrySelect;

export type IssueRow = Prisma.IssueEntryGetPayload<{ select: typeof ISSUE_SELECT }>;

// `id` last keeps pagination stable on ties. Postgres orders enums by declaration order.
const ORDER_BY: Record<IssueSort, Prisma.IssueEntryOrderByWithRelationInput[]> = {
  'date:desc': [{ date: 'desc' }, { createdAt: 'desc' }, { id: 'asc' }],
  'date:asc': [{ date: 'asc' }, { createdAt: 'asc' }, { id: 'asc' }],
  'severity:desc': [{ severity: 'desc' }, { date: 'desc' }, { id: 'asc' }],
  'createdAt:desc': [{ createdAt: 'desc' }, { id: 'asc' }],
};

const missingResolution = () =>
  validationError([{ field: 'resolutionNotes', message: RESOLUTION_NOTES_REQUIRED }]);

export function toIssue(row: IssueRow): Issue {
  return {
    ...row,
    date: toIsoDate(row.date),
    resolvedAt: row.resolvedAt?.toISOString() ?? null,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
  };
}

@Injectable()
export class IssuesService {
  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(EntryScopeService) private readonly scope: EntryScopeService,
  ) {}

  async list(caller: AuthUser, query: IssueListQuery): Promise<IssueListResponse> {
    const { ownerId, from, to, status, severity, sort, page, pageSize } = query;
    const where: Prisma.IssueEntryWhereInput = {
      ...(await this.scope.listOwnerWhere(caller, ownerId)),
      ...((from || to) && {
        date: { ...(from && { gte: fromIsoDate(from) }), ...(to && { lte: fromIsoDate(to) }) },
      }),
      ...(status && { status: { in: status } }),
      ...(severity && { severity: { in: severity } }),
    };
    const [total, rows] = await this.prisma.$transaction([
      this.prisma.issueEntry.count({ where }),
      this.prisma.issueEntry.findMany({
        where,
        select: ISSUE_SELECT,
        orderBy: ORDER_BY[sort],
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
    ]);
    return { data: rows.map(toIssue), page, pageSize, total };
  }

  async get(caller: AuthUser, id: string): Promise<Issue> {
    const row = await this.prisma.issueEntry.findFirst({
      where: { id, owner: ownerScopeWhere(caller) },
      select: ISSUE_SELECT,
    });
    if (!row) throw notFound('Issue not found');
    return toIssue(row);
  }

  async create(caller: AuthUser, body: CreateIssueRequest): Promise<Issue> {
    await this.scope.assertEntryDateAllowed(caller.id, body.date);
    const row = await this.prisma.issueEntry.create({
      data: {
        ...body,
        date: fromIsoDate(body.date),
        ownerId: caller.id,
        resolvedAt: body.status === 'RESOLVED' ? new Date() : null,
      },
      select: ISSUE_SELECT,
    });
    return toIssue(row);
  }

  /**
   * The resolution rule applies to the issue after the change, so a PATCH of just
   * `{ status: 'RESOLVED' }` works when the issue already has notes. Entering RESOLVED sets
   * `resolvedAt`; leaving it clears `resolvedAt` but keeps the notes (spec §4.2 R2).
   */
  async update(
    caller: AuthUser,
    id: string,
    { date, ...body }: UpdateIssueRequest,
  ): Promise<Issue> {
    const current = await this.prisma.issueEntry.findFirst({
      where: { id, ownerId: caller.id },
      select: { status: true, resolutionNotes: true },
    });
    if (!current) throw notFound('Issue not found');
    await this.scope.assertEntryDateAllowed(caller.id, date);

    const status = body.status ?? current.status;
    const notes =
      body.resolutionNotes === undefined ? current.resolutionNotes : body.resolutionNotes;
    if (!hasValidResolution(status, notes)) throw missingResolution();
    const resolvedAt =
      status === current.status ? undefined : status === 'RESOLVED' ? new Date() : null;

    // Only write if status and notes are still what the rule was checked against.
    const { count } = await this.prisma.issueEntry.updateMany({
      where: { id, ownerId: caller.id, ...current },
      data: {
        ...body,
        ...(date && { date: fromIsoDate(date) }),
        ...(resolvedAt !== undefined && { resolvedAt }),
      },
    });
    if (count === 0) {
      throw new ApiException(
        HttpStatus.CONFLICT,
        'INVALID_STATE',
        'This issue changed while you were saving. Reload it and try again.',
      );
    }
    return this.get(caller, id);
  }

  async remove(caller: AuthUser, id: string): Promise<void> {
    const { count } = await this.prisma.issueEntry.deleteMany({
      where: { id, ownerId: caller.id },
    });
    if (count === 0) throw notFound('Issue not found');
  }
}
