import { Inject, Injectable } from '@nestjs/common';
import {
  type CreateTaskRequest,
  type Task,
  type TaskListQuery,
  type TaskListResponse,
  type TaskSort,
  toIsoDate,
  type UpdateTaskRequest,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { ownerScopeWhere } from '../auth/scope.js';
import { notFound } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import { EntryScopeService } from '../entries/entry-scope.service.js';
import type { Prisma } from '../generated/prisma/client.js';
import { fromIsoDate } from '../users/public-user.js';

export const TASK_SELECT = {
  id: true,
  date: true,
  title: true,
  description: true,
  category: true,
  status: true,
  priority: true,
  createdAt: true,
  updatedAt: true,
  owner: { select: { id: true, name: true } },
} as const satisfies Prisma.TaskEntrySelect;

export type TaskRow = Prisma.TaskEntryGetPayload<{ select: typeof TASK_SELECT }>;

// `id` last keeps pagination stable when dates or priorities tie.
const ORDER_BY: Record<TaskSort, Prisma.TaskEntryOrderByWithRelationInput[]> = {
  'date:desc': [{ date: 'desc' }, { createdAt: 'desc' }, { id: 'asc' }],
  'date:asc': [{ date: 'asc' }, { createdAt: 'asc' }, { id: 'asc' }],
  // Postgres orders enums by declaration (LOW < MEDIUM < HIGH).
  'priority:desc': [{ priority: 'desc' }, { date: 'desc' }, { id: 'asc' }],
  'createdAt:desc': [{ createdAt: 'desc' }, { id: 'asc' }],
};

export function toTask(row: TaskRow): Task {
  return {
    ...row,
    date: toIsoDate(row.date),
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
  };
}

@Injectable()
export class TasksService {
  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(EntryScopeService) private readonly scope: EntryScopeService,
  ) {}

  async list(caller: AuthUser, query: TaskListQuery): Promise<TaskListResponse> {
    const { ownerId, from, to, category, status, priority, sort, page, pageSize } = query;
    const where: Prisma.TaskEntryWhereInput = {
      ...(await this.scope.listOwnerWhere(caller, ownerId)),
      ...((from || to) && {
        date: { ...(from && { gte: fromIsoDate(from) }), ...(to && { lte: fromIsoDate(to) }) },
      }),
      ...(category && { category: { in: category } }),
      ...(status && { status: { in: status } }),
      ...(priority && { priority: { in: priority } }),
    };
    const [total, rows] = await this.prisma.$transaction([
      this.prisma.taskEntry.count({ where }),
      this.prisma.taskEntry.findMany({
        where,
        select: TASK_SELECT,
        orderBy: ORDER_BY[sort],
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
    ]);
    return { data: rows.map(toTask), page, pageSize, total };
  }

  async get(caller: AuthUser, id: string): Promise<Task> {
    const row = await this.prisma.taskEntry.findFirst({
      where: { id, owner: ownerScopeWhere(caller) },
      select: TASK_SELECT,
    });
    if (!row) throw notFound('Task not found');
    return toTask(row);
  }

  async create(caller: AuthUser, body: CreateTaskRequest): Promise<Task> {
    await this.scope.assertEntryDateAllowed(caller.id, body.date);
    const row = await this.prisma.taskEntry.create({
      data: { ...body, date: fromIsoDate(body.date), ownerId: caller.id },
      select: TASK_SELECT,
    });
    return toTask(row);
  }

  async update(caller: AuthUser, id: string, { date, ...body }: UpdateTaskRequest): Promise<Task> {
    await this.findOwn(caller, id);
    await this.scope.assertEntryDateAllowed(caller.id, date);
    const row = await this.prisma.taskEntry.update({
      where: { id },
      data: { ...body, ...(date && { date: fromIsoDate(date) }) },
      select: TASK_SELECT,
    });
    return toTask(row);
  }

  async remove(caller: AuthUser, id: string): Promise<void> {
    const { count } = await this.prisma.taskEntry.deleteMany({ where: { id, ownerId: caller.id } });
    if (count === 0) throw notFound('Task not found');
  }

  /** Writes are owner-only; someone else's task answers 404 so its existence isn't revealed. */
  private async findOwn(caller: AuthUser, id: string): Promise<void> {
    const row = await this.prisma.taskEntry.findFirst({
      where: { id, ownerId: caller.id },
      select: { id: true },
    });
    if (!row) throw notFound('Task not found');
  }
}
