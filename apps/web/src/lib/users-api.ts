import {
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

export function listRecruits(query: string): Promise<RecruitListResponse> {
  return apiRequest(`/recruits${query ? `?${query}` : ''}`, { schema: RecruitListResponse });
}

export async function getRecruit(id: string): Promise<RecruitSummary> {
  return (await apiRequest(`/recruits/${encodeURIComponent(id)}`, { schema: RecruitResponse }))
    .data;
}
