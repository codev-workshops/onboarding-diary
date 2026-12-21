import {
  type CreateTaskRequest,
  type Task,
  TaskListResponse,
  TaskResponse,
  type UpdateTaskRequest,
} from '@onboarding-diary/shared';
import { apiRequest } from './api';

export const taskKeys = {
  all: ['tasks'] as const,
  list: (query: string) => ['tasks', 'list', query] as const,
  detail: (id: string) => ['tasks', 'detail', id] as const,
};

export function listTasks(query: string): Promise<TaskListResponse> {
  return apiRequest(`/tasks${query ? `?${query}` : ''}`, { schema: TaskListResponse });
}

export async function getTask(id: string): Promise<Task> {
  return (await apiRequest(`/tasks/${encodeURIComponent(id)}`, { schema: TaskResponse })).data;
}

export async function createTask(body: CreateTaskRequest): Promise<Task> {
  return (await apiRequest('/tasks', { method: 'POST', body, schema: TaskResponse })).data;
}

export async function updateTask(id: string, body: UpdateTaskRequest): Promise<Task> {
  return (await apiRequest(`/tasks/${id}`, { method: 'PATCH', body, schema: TaskResponse })).data;
}

export function deleteTask(id: string): Promise<void> {
  return apiRequest(`/tasks/${id}`, { method: 'DELETE' });
}
