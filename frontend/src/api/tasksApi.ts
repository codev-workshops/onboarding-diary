import { apiClient } from './client';
import type { ChecklistRef } from './checklistsApi';
import type { TagMatchMode } from './tagsApi';
import type { PageResponse } from './types';

export type TaskStatus = 'DRAFT' | 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'COMPLETED';
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH';

export interface TaskItem {
  id: string;
  creatorId: string;
  creatorName: string;
  assigneeId: string;
  assigneeName: string;
  assigneeEmail: string;
  entryDate: string;
  title: string;
  description: string;
  categoryId: string;
  categoryName: string;
  priority: TaskPriority;
  status: TaskStatus;
  departmentId: string | null;
  departmentName: string | null;
  managerId: string | null;
  managerName: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
  /** Any comment ever, withdrawn ones included (detail responses only). */
  everCommented?: boolean | null;
  dueDate: string | null;
  estimateHours: number | null;
  timeSpentMinutes: number;
  /** Past its due date and not completed; computed by the server. */
  overdue: boolean;
  tags?: string[];
  checklist?: ChecklistRef | null;
}

export interface TaskListParams {
  status?: TaskStatus[];
  priority?: TaskPriority[];
  category_id?: string;
  checklist_id?: string;
  from?: string;
  to?: string;
  assignee_id?: string;
  department_id?: string;
  q?: string;
  overdue?: boolean;
  tags?: string[];
  tag_match?: TagMatchMode;
  page?: number;
  size?: number;
}

export interface CreateTaskPayload {
  entryDate: string;
  title: string;
  description: string;
  categoryId: string;
  priority: TaskPriority;
  initialStatus?: 'DRAFT' | 'TODO';
  /** Manager-assigned task: one of the Manager's recruits. */
  assigneeId?: string;
  dueDate?: string;
  estimateHours?: number;
  tags?: string[];
}

/** A record on the other side of a task/issue link. */
export interface LinkedRecord {
  id: string;
  title: string;
  status: string;
  entryDate: string;
  linkedAt: string;
}

export interface NewLinkedIssuePayload {
  entryDate: string;
  title: string;
  description: string;
  severity: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
}

export interface UpdateTaskPayload {
  entryDate?: string;
  title?: string;
  description?: string;
  categoryId?: string;
  priority?: TaskPriority;
  status?: TaskStatus;
  dueDate?: string;
  estimateHours?: number;
  clearDueDate?: boolean;
  clearEstimate?: boolean;
  tags?: string[];
  version: number;
}

function buildTaskQueryParams(params: TaskListParams): Record<string, string | number> {
  const query: Record<string, string | number> = {};
  if (params.status && params.status.length > 0) query.status = params.status.join(',');
  if (params.priority && params.priority.length > 0) query.priority = params.priority.join(',');
  if (params.category_id) query.category_id = params.category_id;
  if (params.checklist_id) query.checklist_id = params.checklist_id;
  if (params.from) query.from = params.from;
  if (params.to) query.to = params.to;
  if (params.assignee_id) query.assignee_id = params.assignee_id;
  if (params.department_id) query.department_id = params.department_id;
  if (params.q?.trim()) query.q = params.q.trim();
  if (params.overdue) query.overdue = 'true';
  if (params.tags && params.tags.length > 0) {
    query.tags = params.tags.join(',');
    if (params.tag_match) query.tag_match = params.tag_match;
  }
  if (params.page !== undefined) query.page = params.page;
  if (params.size !== undefined) query.size = params.size;
  return query;
}

export async function listTasks(params: TaskListParams): Promise<PageResponse<TaskItem>> {
  const { data } = await apiClient.get<PageResponse<TaskItem>>('/api/tasks', {
    params: buildTaskQueryParams(params),
  });
  return data;
}

export interface TaskBoardColumn {
  status: TaskStatus;
  total: number;
  tasks: TaskItem[];
}

export async function getTaskBoard(
  params: Omit<TaskListParams, 'size'> & { limit?: number },
): Promise<TaskBoardColumn[]> {
  const { limit, ...filters } = params;
  const { data } = await apiClient.get<{ columns: TaskBoardColumn[] }>('/api/tasks/board', {
    params: { ...buildTaskQueryParams(filters), ...(limit ? { limit } : {}) },
  });
  return data.columns;
}

export async function getTask(id: string): Promise<TaskItem> {
  const { data } = await apiClient.get<TaskItem>(`/api/tasks/${id}`);
  return data;
}

export async function createTask(payload: CreateTaskPayload): Promise<TaskItem> {
  const { data } = await apiClient.post<TaskItem>('/api/tasks', payload);
  return data;
}

export async function updateTask(id: string, payload: UpdateTaskPayload): Promise<TaskItem> {
  const { data } = await apiClient.patch<TaskItem>(`/api/tasks/${id}`, payload);
  return data;
}

export async function deleteTask(id: string): Promise<void> {
  await apiClient.delete(`/api/tasks/${id}`);
}

export async function listTaskIssues(id: string): Promise<LinkedRecord[]> {
  const { data } = await apiClient.get<LinkedRecord[]>(`/api/tasks/${id}/issues`);
  return data;
}

export async function linkIssueToTask(
  id: string,
  payload: { issueId?: string; newIssue?: NewLinkedIssuePayload; version: number },
): Promise<TaskItem> {
  const { data } = await apiClient.post<TaskItem>(`/api/tasks/${id}/links`, payload);
  return data;
}

export async function unlinkIssueFromTask(id: string, issueId: string, version: number): Promise<TaskItem> {
  const { data } = await apiClient.delete<TaskItem>(`/api/tasks/${id}/links/${issueId}`, { params: { version } });
  return data;
}

export async function listTaskChecklists(): Promise<ChecklistRef[]> {
  const { data } = await apiClient.get<ChecklistRef[]>('/api/tasks/checklists');
  return data;
}

export async function downloadTasksCsv(params: Omit<TaskListParams, 'page' | 'size'>): Promise<void> {
  const response = await apiClient.get<Blob>('/api/tasks/export.csv', {
    params: buildTaskQueryParams(params),
    responseType: 'blob',
  });
  const blobUrl = window.URL.createObjectURL(new Blob([response.data], { type: 'text/csv;charset=utf-8;' }));
  const link = document.createElement('a');
  link.href = blobUrl;
  link.setAttribute('download', 'onboarding-tasks.csv');
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(blobUrl);
}
