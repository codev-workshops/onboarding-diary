import { apiClient } from './client';

export type CommentParent = 'tasks' | 'issues' | 'feedback' | 'notes';

export interface CommentItem {
  id: string;
  authorId: string;
  authorName: string;
  authorRole: string;
  body: string;
  createdAt: string;
  updatedAt: string;
  edited: boolean;
  editableUntil: string;
  canModify: boolean;
  version: number;
}

export async function listComments(parent: CommentParent, parentId: string): Promise<CommentItem[]> {
  const { data } = await apiClient.get<CommentItem[]>(`/api/${parent}/${parentId}/comments`);
  return data;
}

export async function addComment(parent: CommentParent, parentId: string, body: string): Promise<CommentItem> {
  const { data } = await apiClient.post<CommentItem>(`/api/${parent}/${parentId}/comments`, { body });
  return data;
}

export async function updateComment(id: string, body: string, version: number): Promise<CommentItem> {
  const { data } = await apiClient.patch<CommentItem>(`/api/comments/${id}`, { body, version });
  return data;
}

export async function deleteComment(id: string, version: number): Promise<void> {
  await apiClient.delete(`/api/comments/${id}`, { params: { version } });
}
