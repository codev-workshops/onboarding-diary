import { Inject, Injectable } from '@nestjs/common';
import {
  type CreateNoteRequest,
  type Note,
  type NoteListQuery,
  type NoteListResponse,
  type NoteSort,
  toIsoDate,
  type UpdateNoteRequest,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { ownerScopeWhere } from '../auth/scope.js';
import { notFound } from '../common/api-exception.js';
import { PrismaService } from '../database/prisma.service.js';
import { EntryScopeService } from '../entries/entry-scope.service.js';
import type { Prisma } from '../generated/prisma/client.js';
import { fromIsoDate } from '../users/public-user.js';

const NOTE_SELECT = {
  id: true,
  date: true,
  title: true,
  content: true,
  tags: true,
  createdAt: true,
  updatedAt: true,
  owner: { select: { id: true, name: true } },
} as const satisfies Prisma.AdditionalNoteSelect;

type NoteRow = Prisma.AdditionalNoteGetPayload<{ select: typeof NOTE_SELECT }>;

// `id` last keeps pagination stable when dates tie.
const ORDER_BY: Record<NoteSort, Prisma.AdditionalNoteOrderByWithRelationInput[]> = {
  'date:desc': [{ date: 'desc' }, { createdAt: 'desc' }, { id: 'asc' }],
  'date:asc': [{ date: 'asc' }, { createdAt: 'asc' }, { id: 'asc' }],
  'createdAt:desc': [{ createdAt: 'desc' }, { id: 'asc' }],
};

/** Prisma's `contains` passes `%` and `_` through to ILIKE; escape them so `q` is plain text. */
function escapeLike(text: string): string {
  return text.replace(/[\\%_]/g, '\\$&');
}

function toNote(row: NoteRow): Note {
  return {
    ...row,
    date: toIsoDate(row.date),
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
  };
}

@Injectable()
export class NotesService {
  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(EntryScopeService) private readonly scope: EntryScopeService,
  ) {}

  async list(caller: AuthUser, query: NoteListQuery): Promise<NoteListResponse> {
    const { ownerId, from, to, tag, q, sort, page, pageSize } = query;
    const where: Prisma.AdditionalNoteWhereInput = {
      ...(await this.scope.listOwnerWhere(caller, ownerId)),
      ...((from || to) && {
        date: { ...(from && { gte: fromIsoDate(from) }), ...(to && { lte: fromIsoDate(to) }) },
      }),
      // Tags are stored lowercase, so a tag filter matches case-insensitively.
      ...(tag && { tags: { has: tag.toLowerCase() } }),
      ...(q && {
        OR: [
          { title: { contains: escapeLike(q), mode: 'insensitive' } },
          { content: { contains: escapeLike(q), mode: 'insensitive' } },
        ],
      }),
    };
    const [total, rows] = await this.prisma.$transaction([
      this.prisma.additionalNote.count({ where }),
      this.prisma.additionalNote.findMany({
        where,
        select: NOTE_SELECT,
        orderBy: ORDER_BY[sort],
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
    ]);
    return { data: rows.map(toNote), page, pageSize, total };
  }

  async get(caller: AuthUser, id: string): Promise<Note> {
    const row = await this.prisma.additionalNote.findFirst({
      where: { id, owner: ownerScopeWhere(caller) },
      select: NOTE_SELECT,
    });
    if (!row) throw notFound('Note not found');
    return toNote(row);
  }

  async create(caller: AuthUser, body: CreateNoteRequest): Promise<Note> {
    await this.scope.assertEntryDateAllowed(caller.id, body.date);
    const row = await this.prisma.additionalNote.create({
      data: { ...body, date: fromIsoDate(body.date), ownerId: caller.id },
      select: NOTE_SELECT,
    });
    return toNote(row);
  }

  async update(caller: AuthUser, id: string, { date, ...body }: UpdateNoteRequest): Promise<Note> {
    await this.findOwn(caller, id);
    await this.scope.assertEntryDateAllowed(caller.id, date);
    const row = await this.prisma.additionalNote.update({
      where: { id },
      data: { ...body, ...(date && { date: fromIsoDate(date) }) },
      select: NOTE_SELECT,
    });
    return toNote(row);
  }

  async remove(caller: AuthUser, id: string): Promise<void> {
    const { count } = await this.prisma.additionalNote.deleteMany({
      where: { id, ownerId: caller.id },
    });
    if (count === 0) throw notFound('Note not found');
  }

  /** Writes are owner-only; someone else's note answers 404 so it isn't revealed. */
  private async findOwn(caller: AuthUser, id: string): Promise<void> {
    const row = await this.prisma.additionalNote.findFirst({
      where: { id, ownerId: caller.id },
      select: { id: true },
    });
    if (!row) throw notFound('Note not found');
  }
}
