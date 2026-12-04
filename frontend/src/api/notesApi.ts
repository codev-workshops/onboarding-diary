import { apiClient } from './client';
import type { TagMatchMode } from './tagsApi';
import type { PageResponse } from './types';

export type NoteStatus = 'PRIVATE' | 'SHARED_WITH_MANAGER' | 'CLOSED';

export interface NoteItem {
  id: string;
  ownerId: string;
  ownerName: string;
  ownerEmail: string;
  entryDate: string;
  title: string;
  content: string;
  tags: string[];
  status: NoteStatus;
  departmentId: string | null;
  departmentName: string | null;
  managerId: string | null;
  managerName: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface NoteListParams {
  page?: number;
  size?: number;
  status?: NoteStatus[];
  tag?: string;
  tags?: string[];
  tagMatch?: TagMatchMode;
  from?: string;
  to?: string;
  recruitId?: string;
  departmentId?: string;
  q?: string;
}

export interface CreateNotePayload {
  entryDate: string;
  title: string;
  content: string;
  tags: string[];
}

export interface UpdateNotePayload {
  entryDate?: string;
  title?: string;
  content?: string;
  tags?: string[];
  version: number;
}

function buildQueryParams(params: NoteListParams, includePagination: boolean): Record<string, string | number> {
  const query: Record<string, string | number> = {};
  if (includePagination) {
    if (params.page !== undefined) query.page = params.page;
    if (params.size !== undefined) query.size = params.size;
  }
  if (params.status && params.status.length > 0) query.status = params.status.join(',');
  if (params.tags && params.tags.length > 0) {
    query.tags = params.tags.join(',');
    if (params.tagMatch) query.tag_match = params.tagMatch;
  } else if (params.tag && params.tag.trim()) {
    query.tag = params.tag.trim();
  }
  if (params.from) query.from = params.from;
  if (params.to) query.to = params.to;
  if (params.recruitId) query.recruit_id = params.recruitId;
  if (params.departmentId) query.department_id = params.departmentId;
  if (params.q && params.q.trim()) query.q = params.q.trim();
  return query;
}

export async function listNotes(params: NoteListParams): Promise<PageResponse<NoteItem>> {
  const response = await apiClient.get<PageResponse<NoteItem>>('/api/notes', {
    params: buildQueryParams(params, true),
  });
  return response.data;
}

export async function getNote(id: string): Promise<NoteItem> {
  const response = await apiClient.get<NoteItem>(`/api/notes/${id}`);
  return response.data;
}

export async function createNote(payload: CreateNotePayload): Promise<NoteItem> {
  const response = await apiClient.post<NoteItem>('/api/notes', payload);
  return response.data;
}

export async function updateNote(id: string, payload: UpdateNotePayload): Promise<NoteItem> {
  const response = await apiClient.patch<NoteItem>(`/api/notes/${id}`, payload);
  return response.data;
}

export async function shareNote(id: string, payload: UpdateNotePayload): Promise<NoteItem> {
  const response = await apiClient.post<NoteItem>(`/api/notes/${id}/share`, payload);
  return response.data;
}

export async function closeNote(id: string, payload: UpdateNotePayload): Promise<NoteItem> {
  const response = await apiClient.post<NoteItem>(`/api/notes/${id}/close`, payload);
  return response.data;
}

export async function acknowledgeNote(id: string, version: number, comment?: string): Promise<NoteItem> {
  const response = await apiClient.post<NoteItem>(`/api/notes/${id}/acknowledge`, { version, comment });
  return response.data;
}

export async function deleteNote(id: string, version: number): Promise<void> {
  await apiClient.delete(`/api/notes/${id}`, { params: { version } });
}

export async function downloadNotesCsv(params: NoteListParams): Promise<void> {
  const response = await apiClient.get<Blob>('/api/notes/export.csv', {
    params: buildQueryParams(params, false),
    responseType: 'blob',
  });
  const url = window.URL.createObjectURL(new Blob([response.data], { type: 'text/csv;charset=utf-8;' }));
  const link = document.createElement('a');
  link.href = url;
  link.setAttribute('download', 'onboarding-notes.csv');
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
}

export function parseTagsInput(raw: string): string[] {
  const seen = new Set<string>();
  const result: string[] = [];
  for (const part of raw.split(',')) {
    const cleaned = part.trim().toLowerCase();
    if (cleaned && !seen.has(cleaned)) {
      seen.add(cleaned);
      result.push(cleaned);
    }
  }
  return result;
}

export function validateTags(tags: string[]): string | null {
  if (tags.length > 20) return 'A note can have at most 20 unique tags.';
  if (tags.some((t) => t.length > 30)) return 'Each tag must be at most 30 characters.';
  return null;
}
