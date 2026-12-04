import { apiClient } from './client';
import type { TagMatchMode } from './tagsApi';
import type { CreateTaskPayload, LinkedRecord } from './tasksApi';
import type { PageResponse } from './types';

export type IssueSeverity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type IssueStatus = 'DRAFT' | 'OPEN' | 'IN_PROGRESS' | 'RESOLVED';

export interface IssueItem {
  id: string;
  ownerId: string;
  ownerName: string;
  ownerEmail: string;
  entryDate: string;
  title: string;
  description: string;
  severity: IssueSeverity;
  status: IssueStatus;
  resolutionNotes: string | null;
  departmentId: string | null;
  departmentName: string | null;
  managerId: string | null;
  managerName: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
  tags?: string[];
}

export interface IssueListParams {
  page?: number;
  size?: number;
  status?: IssueStatus[];
  severity?: IssueSeverity[];
  from?: string;
  to?: string;
  recruitId?: string;
  departmentId?: string;
  q?: string;
  tags?: string[];
  tagMatch?: TagMatchMode;
}

export interface CreateIssuePayload {
  entryDate: string;
  title: string;
  description: string;
  severity: IssueSeverity;
  initialStatus: 'DRAFT' | 'OPEN';
  tags?: string[];
}

export interface UpdateIssuePayload {
  entryDate?: string;
  title?: string;
  description?: string;
  severity?: IssueSeverity;
  status?: IssueStatus;
  resolutionNotes?: string;
  tags?: string[];
  version: number;
}

function buildQueryParams(params: IssueListParams, includePagination: boolean): Record<string, string | number> {
  const query: Record<string, string | number> = {};
  if (includePagination) {
    if (params.page !== undefined) query.page = params.page;
    if (params.size !== undefined) query.size = params.size;
  }
  if (params.status && params.status.length > 0) query.status = params.status.join(',');
  if (params.severity && params.severity.length > 0) query.severity = params.severity.join(',');
  if (params.from) query.from = params.from;
  if (params.to) query.to = params.to;
  if (params.recruitId) query.recruit_id = params.recruitId;
  if (params.departmentId) query.department_id = params.departmentId;
  if (params.q && params.q.trim()) query.q = params.q.trim();
  if (params.tags && params.tags.length > 0) {
    query.tags = params.tags.join(',');
    if (params.tagMatch) query.tag_match = params.tagMatch;
  }
  return query;
}

export async function listIssues(params: IssueListParams): Promise<PageResponse<IssueItem>> {
  const response = await apiClient.get<PageResponse<IssueItem>>('/api/issues', {
    params: buildQueryParams(params, true),
  });
  return response.data;
}

export async function getIssue(id: string): Promise<IssueItem> {
  const response = await apiClient.get<IssueItem>(`/api/issues/${id}`);
  return response.data;
}

export async function createIssue(payload: CreateIssuePayload): Promise<IssueItem> {
  const response = await apiClient.post<IssueItem>('/api/issues', payload);
  return response.data;
}

export async function updateIssue(id: string, payload: UpdateIssuePayload): Promise<IssueItem> {
  const response = await apiClient.patch<IssueItem>(`/api/issues/${id}`, payload);
  return response.data;
}

export async function listIssueTasks(id: string): Promise<LinkedRecord[]> {
  const { data } = await apiClient.get<LinkedRecord[]>(`/api/issues/${id}/tasks`);
  return data;
}

export async function linkTaskToIssue(
  id: string,
  payload: { taskId?: string; newTask?: CreateTaskPayload; version: number },
): Promise<IssueItem> {
  const { data } = await apiClient.post<IssueItem>(`/api/issues/${id}/links`, payload);
  return data;
}

export async function unlinkTaskFromIssue(id: string, taskId: string, version: number): Promise<IssueItem> {
  const { data } = await apiClient.delete<IssueItem>(`/api/issues/${id}/links/${taskId}`, { params: { version } });
  return data;
}

export async function deleteIssue(id: string): Promise<void> {
  await apiClient.delete(`/api/issues/${id}`);
}

export async function downloadIssuesCsv(params: IssueListParams): Promise<void> {
  const response = await apiClient.get<Blob>('/api/issues/export.csv', {
    params: buildQueryParams(params, false),
    responseType: 'blob',
  });
  const url = window.URL.createObjectURL(new Blob([response.data], { type: 'text/csv;charset=utf-8;' }));
  const link = document.createElement('a');
  link.href = url;
  link.setAttribute('download', 'onboarding-issues.csv');
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
}
