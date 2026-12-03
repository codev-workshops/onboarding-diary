import { apiClient } from './client';
import type { PageResponse } from './types';

export type FeedbackType = 'POSITIVE' | 'SUGGESTION' | 'CONCERN';
export type FeedbackStatus = 'DRAFT' | 'SUBMITTED' | 'CLOSED';

export interface FeedbackItem {
  id: string;
  ownerId: string;
  ownerName: string;
  ownerEmail: string;
  entryDate: string;
  subject: string;
  type: FeedbackType;
  details: string;
  status: FeedbackStatus;
  departmentId: string | null;
  departmentName: string | null;
  managerId: string | null;
  managerName: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface FeedbackListParams {
  page?: number;
  size?: number;
  status?: FeedbackStatus[];
  type?: FeedbackType[];
  from?: string;
  to?: string;
  recruitId?: string;
  departmentId?: string;
  q?: string;
}

export interface CreateFeedbackPayload {
  entryDate: string;
  subject: string;
  type: FeedbackType;
  details: string;
  initialStatus: 'DRAFT' | 'SUBMITTED';
}

export interface UpdateFeedbackPayload {
  entryDate?: string;
  subject?: string;
  type?: FeedbackType;
  details?: string;
  status?: FeedbackStatus;
  version: number;
}

function buildQueryParams(params: FeedbackListParams, includePagination: boolean): Record<string, string | number> {
  const query: Record<string, string | number> = {};
  if (includePagination) {
    if (params.page !== undefined) query.page = params.page;
    if (params.size !== undefined) query.size = params.size;
  }
  if (params.status && params.status.length > 0) query.status = params.status.join(',');
  if (params.type && params.type.length > 0) query.type = params.type.join(',');
  if (params.from) query.from = params.from;
  if (params.to) query.to = params.to;
  if (params.recruitId) query.recruit_id = params.recruitId;
  if (params.departmentId) query.department_id = params.departmentId;
  if (params.q && params.q.trim()) query.q = params.q.trim();
  return query;
}

export async function listFeedback(params: FeedbackListParams): Promise<PageResponse<FeedbackItem>> {
  const response = await apiClient.get<PageResponse<FeedbackItem>>('/api/feedback', {
    params: buildQueryParams(params, true),
  });
  return response.data;
}

export async function getFeedback(id: string): Promise<FeedbackItem> {
  const response = await apiClient.get<FeedbackItem>(`/api/feedback/${id}`);
  return response.data;
}

export async function createFeedback(payload: CreateFeedbackPayload): Promise<FeedbackItem> {
  const response = await apiClient.post<FeedbackItem>('/api/feedback', payload);
  return response.data;
}

export async function updateFeedback(id: string, payload: UpdateFeedbackPayload): Promise<FeedbackItem> {
  const response = await apiClient.patch<FeedbackItem>(`/api/feedback/${id}`, payload);
  return response.data;
}

export async function closeFeedback(id: string, version: number): Promise<FeedbackItem> {
  const response = await apiClient.post<FeedbackItem>(`/api/feedback/${id}/close`, { version });
  return response.data;
}

export async function acknowledgeFeedback(id: string, version: number, comment?: string): Promise<FeedbackItem> {
  const response = await apiClient.post<FeedbackItem>(`/api/feedback/${id}/acknowledge`, { version, comment });
  return response.data;
}

export async function deleteFeedback(id: string): Promise<void> {
  await apiClient.delete(`/api/feedback/${id}`);
}

export async function downloadFeedbackCsv(params: FeedbackListParams): Promise<void> {
  const response = await apiClient.get<Blob>('/api/feedback/export.csv', {
    params: buildQueryParams(params, false),
    responseType: 'blob',
  });
  const url = window.URL.createObjectURL(new Blob([response.data], { type: 'text/csv;charset=utf-8;' }));
  const link = document.createElement('a');
  link.href = url;
  link.setAttribute('download', 'onboarding-feedback.csv');
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
}
