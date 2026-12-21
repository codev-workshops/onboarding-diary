import {
  type CreateNoteRequest,
  type Note,
  NoteListResponse,
  NoteResponse,
  type UpdateNoteRequest,
} from '@onboarding-diary/shared';
import { apiRequest } from './api';

export const noteKeys = {
  all: ['notes'] as const,
  list: (query: string) => ['notes', 'list', query] as const,
  detail: (id: string) => ['notes', 'detail', id] as const,
};

export function listNotes(query: string): Promise<NoteListResponse> {
  return apiRequest(`/notes${query ? `?${query}` : ''}`, { schema: NoteListResponse });
}

export async function getNote(id: string): Promise<Note> {
  return (await apiRequest(`/notes/${encodeURIComponent(id)}`, { schema: NoteResponse })).data;
}

export async function createNote(body: CreateNoteRequest): Promise<Note> {
  return (await apiRequest('/notes', { method: 'POST', body, schema: NoteResponse })).data;
}

export async function updateNote(id: string, body: UpdateNoteRequest): Promise<Note> {
  return (await apiRequest(`/notes/${id}`, { method: 'PATCH', body, schema: NoteResponse })).data;
}

export function deleteNote(id: string): Promise<void> {
  return apiRequest(`/notes/${id}`, { method: 'DELETE' });
}
