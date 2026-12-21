import { type PublicUser, toIsoDate } from '@onboarding-diary/shared';
import type { Prisma } from '../generated/prisma/client.js';

export const PUBLIC_USER_SELECT = {
  id: true,
  email: true,
  name: true,
  role: true,
  department: true,
  startDate: true,
  isActive: true,
  manager: { select: { id: true, name: true } },
} as const satisfies Prisma.UserSelect;

export type PublicUserRow = Prisma.UserGetPayload<{ select: typeof PUBLIC_USER_SELECT }>;

export function toPublicUser(user: PublicUserRow): PublicUser {
  return { ...user, startDate: toIsoDate(user.startDate) };
}

export function fromIsoDate(date: string): Date {
  return new Date(`${date}T00:00:00Z`);
}
