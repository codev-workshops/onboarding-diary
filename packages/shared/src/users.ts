import { z } from 'zod';
import { Department, PublicUser, StartDate } from './auth.js';
import { csvEnum, listResponse, PAGE_QUERY, Uuid } from './entries.js';
import { Role } from './enums.js';

export const USER_SEARCH_MAX = 50;

/** Free-text search; an empty value means no search. */
const SearchText = z
  .string()
  .trim()
  .max(USER_SEARCH_MAX, `Must be at most ${USER_SEARCH_MAX} characters`)
  .transform((v) => v || undefined);

export const BooleanParam = z.enum(['true', 'false']).transform((v) => v === 'true');

export const UserSort = z.enum(['name:asc', 'createdAt:desc', 'startDate:desc']);
export type UserSort = z.infer<typeof UserSort>;

export const USER_SORT_LABELS: Record<UserSort, string> = {
  'name:asc': 'Name',
  'createdAt:desc': 'Recently joined',
  'startDate:desc': 'Latest start date',
};

/** Spec §6.3: `GET /users` (admin). `unassigned=true` → recruits without a manager. */
export const UserListQuery = z
  .strictObject({
    q: SearchText.optional(),
    role: csvEnum(Role).optional(),
    isActive: BooleanParam.optional(),
    managerId: Uuid.optional(),
    unassigned: z
      .literal('true', { error: 'Must be true' })
      .transform(() => true)
      .optional(),
    sort: UserSort.default('name:asc'),
    ...PAGE_QUERY,
  })
  .refine((v) => !(v.unassigned && v.managerId), {
    path: ['unassigned'],
    message: 'Cannot be combined with a manager filter',
  });
export type UserListQuery = z.output<typeof UserListQuery>;

export const MANAGER_ONLY_FOR_RECRUITS = 'Only recruits can have a manager';

/** Spec §6.3 / §8.3. Role, manager and admin-count rules are checked by the server. */
export const UpdateUserRequest = z
  .strictObject({
    role: Role.optional(),
    department: Department.optional(),
    startDate: StartDate.optional(),
    managerId: Uuid.nullable().optional(),
    isActive: z.boolean().optional(),
  })
  .refine((v) => !v.managerId || v.role === undefined || v.role === 'RECRUIT', {
    path: ['managerId'],
    message: MANAGER_ONLY_FOR_RECRUITS,
  });
export type UpdateUserRequest = z.infer<typeof UpdateUserRequest>;

export const UserResponse = z.object({ data: PublicUser });
export type UserResponse = z.infer<typeof UserResponse>;

export const UserListResponse = listResponse(PublicUser);
export type UserListResponse = z.infer<typeof UserListResponse>;

/** Spec §6.3: `GET /recruits` (manager: assigned recruits; admin: all recruits). */
export const RecruitListQuery = z.strictObject({ q: SearchText.optional(), ...PAGE_QUERY });
export type RecruitListQuery = z.output<typeof RecruitListQuery>;

export const RecruitSummary = PublicUser.extend({
  /** Negative before the start date. */
  daysSinceStart: z.number().int(),
  taskCompletion: z.object({
    done: z.number().int(),
    total: z.number().int(),
    pct: z.number().int(),
  }),
  /** Issues not yet resolved. */
  openIssues: z.number().int(),
  /** Most recent change to any of the recruit's entries. */
  lastActivityAt: z.iso.datetime().nullable(),
});
export type RecruitSummary = z.infer<typeof RecruitSummary>;

export const RecruitResponse = z.object({ data: RecruitSummary });
export type RecruitResponse = z.infer<typeof RecruitResponse>;

export const RecruitListResponse = listResponse(RecruitSummary);
export type RecruitListResponse = z.infer<typeof RecruitListResponse>;
