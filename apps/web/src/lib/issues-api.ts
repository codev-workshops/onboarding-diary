import {
  type CreateIssueRequest,
  type Issue,
  IssueListResponse,
  IssueResponse,
  type UpdateIssueRequest,
} from '@onboarding-diary/shared';
import { apiRequest } from './api';

export const issueKeys = {
  all: ['issues'] as const,
  list: (query: string) => ['issues', 'list', query] as const,
  detail: (id: string) => ['issues', 'detail', id] as const,
};

export function listIssues(query: string): Promise<IssueListResponse> {
  return apiRequest(`/issues${query ? `?${query}` : ''}`, { schema: IssueListResponse });
}

export async function getIssue(id: string): Promise<Issue> {
  return (await apiRequest(`/issues/${encodeURIComponent(id)}`, { schema: IssueResponse })).data;
}

export async function createIssue(body: CreateIssueRequest): Promise<Issue> {
  return (await apiRequest('/issues', { method: 'POST', body, schema: IssueResponse })).data;
}

export async function updateIssue(id: string, body: UpdateIssueRequest): Promise<Issue> {
  return (await apiRequest(`/issues/${id}`, { method: 'PATCH', body, schema: IssueResponse })).data;
}

export function deleteIssue(id: string): Promise<void> {
  return apiRequest(`/issues/${id}`, { method: 'DELETE' });
}
