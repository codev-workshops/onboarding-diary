import { Inject, Injectable } from '@nestjs/common';
import {
  MANAGER_ONLY_FOR_RECRUITS,
  type PublicUser,
  type UpdateUserRequest,
  type UserListQuery,
  type UserListResponse,
  type UserSort,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { RefreshTokenService } from '../auth/refresh-token.service.js';
import { invalidState, notFound, validationError } from '../common/api-exception.js';
import { escapeLike } from '../common/escape-like.js';
import { PrismaService } from '../database/prisma.service.js';
import type { Prisma } from '../generated/prisma/client.js';
import { fromIsoDate, PUBLIC_USER_SELECT, toPublicUser } from './public-user.js';

const ORDER_BY: Record<UserSort, Prisma.UserOrderByWithRelationInput[]> = {
  'name:asc': [{ name: 'asc' }, { id: 'asc' }],
  'createdAt:desc': [{ createdAt: 'desc' }, { id: 'asc' }],
  'startDate:desc': [{ startDate: 'desc' }, { name: 'asc' }, { id: 'asc' }],
};

/** Spec §4.4 / §6.3 / §8.3: admin user management. */
@Injectable()
export class UsersService {
  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(RefreshTokenService) private readonly refreshTokens: RefreshTokenService,
  ) {}

  async list(query: UserListQuery): Promise<UserListResponse> {
    const { q, role, isActive, managerId, unassigned, sort, page, pageSize } = query;
    const filters: Prisma.UserWhereInput[] = [];
    if (q) {
      const contains = escapeLike(q);
      filters.push({
        OR: [
          { name: { contains, mode: 'insensitive' } },
          { email: { contains, mode: 'insensitive' } },
        ],
      });
    }
    if (role) filters.push({ role: { in: role } });
    if (isActive !== undefined) filters.push({ isActive });
    if (managerId) filters.push({ managerId });
    if (unassigned) filters.push({ role: 'RECRUIT', managerId: null });
    const where: Prisma.UserWhereInput = { AND: filters };

    const [total, rows] = await this.prisma.$transaction([
      this.prisma.user.count({ where }),
      this.prisma.user.findMany({
        where,
        select: PUBLIC_USER_SELECT,
        orderBy: ORDER_BY[sort],
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
    ]);
    return { data: rows.map(toPublicUser), page, pageSize, total };
  }

  async get(id: string): Promise<PublicUser> {
    const row = await this.prisma.user.findUnique({ where: { id }, select: PUBLIC_USER_SELECT });
    if (!row) throw notFound('User not found');
    return toPublicUser(row);
  }

  async update(caller: AuthUser, id: string, body: UpdateUserRequest): Promise<PublicUser> {
    return this.prisma.$transaction(async (tx) => {
      // Lock the active admins so two concurrent edits can't both remove "another" admin.
      await tx.$queryRaw`SELECT id FROM "User" WHERE role = 'ADMIN' AND "isActive" ORDER BY id FOR UPDATE`;
      const current = await tx.user.findUnique({
        where: { id },
        select: { role: true, isActive: true, managerId: true },
      });
      if (!current) throw notFound('User not found');

      const role = body.role ?? current.role;
      const isActive = body.isActive ?? current.isActive;
      if (id === caller.id && !isActive) {
        throw invalidState('You cannot deactivate your own account');
      }
      if (current.role === 'ADMIN' && current.isActive && (role !== 'ADMIN' || !isActive)) {
        const activeAdmins = await tx.user.count({ where: { role: 'ADMIN', isActive: true } });
        if (activeAdmins <= 1) {
          throw invalidState('The last active admin cannot be demoted or deactivated');
        }
      }

      let managerId = body.managerId === undefined ? current.managerId : body.managerId;
      if (role !== 'RECRUIT') {
        if (body.managerId) {
          throw validationError([{ field: 'managerId', message: MANAGER_ONLY_FOR_RECRUITS }]);
        }
        managerId = null;
      } else if (body.managerId) {
        if (body.managerId.toLowerCase() === id) {
          throw validationError([{ field: 'managerId', message: 'Cannot be the user themself' }]);
        }
        const manager = await tx.user.findFirst({
          where: { id: body.managerId, role: 'MANAGER', isActive: true },
          select: { id: true },
        });
        if (!manager) {
          throw validationError([{ field: 'managerId', message: 'Must be an active manager' }]);
        }
      }

      if (current.role === 'MANAGER' && role !== 'MANAGER') {
        await tx.user.updateMany({ where: { managerId: id }, data: { managerId: null } });
      }
      const { department, startDate } = body;
      const row = await tx.user.update({
        where: { id },
        data: {
          role,
          isActive,
          managerId,
          // Invalidates access tokens issued before deactivation, so reactivating can't revive them.
          ...(current.isActive && !isActive && { tokenVersion: { increment: 1 } }),
          ...(department && { department }),
          ...(startDate && { startDate: fromIsoDate(startDate) }),
        },
        select: PUBLIC_USER_SELECT,
      });
      if (!isActive) await this.refreshTokens.revokeAll(id, tx);
      return toPublicUser(row);
    });
  }
}
