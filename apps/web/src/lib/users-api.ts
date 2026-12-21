import {
  MAX_PAGE_SIZE,
  type PublicUser,
  type RecruitSummary,
  RecruitListResponse,
  RecruitResponse,
  type UpdateUserRequest,
  UserListResponse,
  UserResponse,
} from '@onboarding-diary/shared';
import { apiRequest } from './api';

export const userKeys = {
  all: ['users'] as const,
  list: (query: string) => ['users', 'list', query] as const,
  detail: (id: string) => ['users', 'detail', id] as const,
};

export const recruitKeys = {
  all: ['recruits'] as const,
  list: (query: string) => ['recruits', 'list', query] as const,
  detail: (id: string) => ['recruits', 'detail', id] as const,
  allList: ['recruits', 'all'] as const,
};

export function listUsers(query: string): Promise<UserListResponse> {
  return apiRequest(`/users${query ? `?${query}` : ''}`, { schema: UserListResponse });
}

export async function getUser(id: string): Promise<PublicUser> {
  return (await apiRequest(`/users/${encodeURIComponent(id)}`, { schema: UserResponse })).data;
}

export async function updateUser(id: string, body: UpdateUserRequest): Promise<PublicUser> {
  return (await apiRequest(`/users/${id}`, { method: 'PATCH', body, schema: UserResponse })).data;
}

/** Every recruit in scope, a page of the maximum size at a time (for pickers). */
export async function listAllRecruits(): Promise<RecruitSummary[]> {
  const all: RecruitSummary[] = [];
  for (let page = 1; ; page++) {
    const res = await listRecruits(`page=${page}&pageSize=${MAX_PAGE_SIZE}`);
    all.push(...res.data);
    if (res.data.length === 0 || all.length >= res.total) return all;
  }
}

export function listRecruits(query: string): Promise<RecruitListResponse> {
  return apiRequest(`/recruits${query ? `?${query}` : ''}`, { schema: RecruitListResponse });
}

export async function getRecruit(id: string): Promise<RecruitSummary> {
  return (await apiRequest(`/recruits/${encodeURIComponent(id)}`, { schema: RecruitResponse }))
    .data;
}
