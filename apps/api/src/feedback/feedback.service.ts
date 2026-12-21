import { Inject, Injectable } from '@nestjs/common';
import {
  type CreateFeedbackRequest,
  type Feedback,
  type FeedbackListQuery,
  type FeedbackListResponse,
  type FeedbackSort,
  toIsoDate,
  type UpdateFeedbackRequest,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { ownerScopeWhere } from '../auth/scope.js';
import { notFound } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import { EntryScopeService } from '../entries/entry-scope.service.js';
import type { Prisma } from '../generated/prisma/client.js';
import { fromIsoDate } from '../users/public-user.js';

export const FEEDBACK_SELECT = {
  id: true,
  date: true,
  subject: true,
  type: true,
  details: true,
  createdAt: true,
  updatedAt: true,
  owner: { select: { id: true, name: true } },
} as const satisfies Prisma.FeedbackNoteSelect;

export type FeedbackRow = Prisma.FeedbackNoteGetPayload<{ select: typeof FEEDBACK_SELECT }>;

// `id` last keeps pagination stable when dates tie.
const ORDER_BY: Record<FeedbackSort, Prisma.FeedbackNoteOrderByWithRelationInput[]> = {
  'date:desc': [{ date: 'desc' }, { createdAt: 'desc' }, { id: 'asc' }],
  'date:asc': [{ date: 'asc' }, { createdAt: 'asc' }, { id: 'asc' }],
  'createdAt:desc': [{ createdAt: 'desc' }, { id: 'asc' }],
};

export function toFeedback(row: FeedbackRow): Feedback {
  return {
    ...row,
    date: toIsoDate(row.date),
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
  };
}

@Injectable()
export class FeedbackService {
  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(EntryScopeService) private readonly scope: EntryScopeService,
  ) {}

  async list(caller: AuthUser, query: FeedbackListQuery): Promise<FeedbackListResponse> {
    const { ownerId, from, to, type, sort, page, pageSize } = query;
    const where: Prisma.FeedbackNoteWhereInput = {
      ...(await this.scope.listOwnerWhere(caller, ownerId)),
      ...((from || to) && {
        date: { ...(from && { gte: fromIsoDate(from) }), ...(to && { lte: fromIsoDate(to) }) },
      }),
      ...(type && { type: { in: type } }),
    };
    const [total, rows] = await this.prisma.$transaction([
      this.prisma.feedbackNote.count({ where }),
      this.prisma.feedbackNote.findMany({
        where,
        select: FEEDBACK_SELECT,
        orderBy: ORDER_BY[sort],
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
    ]);
    return { data: rows.map(toFeedback), page, pageSize, total };
  }

  async get(caller: AuthUser, id: string): Promise<Feedback> {
    const row = await this.prisma.feedbackNote.findFirst({
      where: { id, owner: ownerScopeWhere(caller) },
      select: FEEDBACK_SELECT,
    });
    if (!row) throw notFound('Feedback not found');
    return toFeedback(row);
  }

  async create(caller: AuthUser, body: CreateFeedbackRequest): Promise<Feedback> {
    await this.scope.assertEntryDateAllowed(caller.id, body.date);
    const row = await this.prisma.feedbackNote.create({
      data: { ...body, date: fromIsoDate(body.date), ownerId: caller.id },
      select: FEEDBACK_SELECT,
    });
    return toFeedback(row);
  }

  async update(
    caller: AuthUser,
    id: string,
    { date, ...body }: UpdateFeedbackRequest,
  ): Promise<Feedback> {
    await this.findOwn(caller, id);
    await this.scope.assertEntryDateAllowed(caller.id, date);
    const row = await this.prisma.feedbackNote.update({
      where: { id },
      data: { ...body, ...(date && { date: fromIsoDate(date) }) },
      select: FEEDBACK_SELECT,
    });
    return toFeedback(row);
  }

  async remove(caller: AuthUser, id: string): Promise<void> {
    const { count } = await this.prisma.feedbackNote.deleteMany({
      where: { id, ownerId: caller.id },
    });
    if (count === 0) throw notFound('Feedback not found');
  }

  /** Writes are owner-only; someone else's feedback answers 404 so it isn't revealed. */
  private async findOwn(caller: AuthUser, id: string): Promise<void> {
    const row = await this.prisma.feedbackNote.findFirst({
      where: { id, ownerId: caller.id },
      select: { id: true },
    });
    if (!row) throw notFound('Feedback not found');
  }
}
