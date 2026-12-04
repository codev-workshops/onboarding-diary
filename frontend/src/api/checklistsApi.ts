import { apiClient } from './client';
import type { RecruitOption } from './adminApi';
import type { TaskPriority } from './tasksApi';

export type ChecklistCreationMode = 'AUTO' | 'MANUAL';

export interface ChecklistRef {
  id: string;
  name: string;
}

export interface ChecklistItemResponse {
  id: string;
  sortOrder: number;
  title: string;
  description: string;
  categoryId: string | null;
  categoryName: string | null;
  priority: TaskPriority;
  dueInDays: number | null;
  estimateHours: number | null;
}

export interface ChecklistSummaryResponse {
  id: string;
  departmentId: string;
  departmentName: string;
  name: string;
  description: string;
  creationMode: ChecklistCreationMode;
  enabled: boolean;
  itemCount: number;
  runCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface ChecklistDetailResponse {
  id: string;
  departmentId: string;
  departmentName: string;
  name: string;
  description: string;
  creationMode: ChecklistCreationMode;
  enabled: boolean;
  runCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
  items: ChecklistItemResponse[];
}

export interface ChecklistProgressDto {
  runId: string;
  checklistId: string;
  checklistName: string;
  recruitId: string;
  recruitName: string;
  mode: ChecklistCreationMode;
  generatedByName: string;
  generatedAt: string;
  totalTasks: number;
  completedTasks: number;
  totalEstimateHours: number;
  completedEstimateHours: number;
  loggedHours: number;
  overdueTasks: number;
}

export interface ChecklistItemPayload {
  sortOrder: number;
  title: string;
  description?: string;
  categoryId?: string | null;
  priority: TaskPriority;
  dueInDays?: number | null;
  estimateHours?: number | null;
}

export interface CreateChecklistPayload {
  departmentId: string;
  name: string;
  description?: string;
  creationMode: ChecklistCreationMode;
  enabled?: boolean;
  items?: ChecklistItemPayload[];
}

export interface UpdateChecklistPayload {
  departmentId?: string;
  name: string;
  description?: string;
  creationMode: ChecklistCreationMode;
  enabled?: boolean;
  version: number;
  items: ChecklistItemPayload[];
}

export interface DuplicateChecklistPayload {
  departmentId: string;
  name?: string;
  createMissingCategories: boolean;
}

export async function listChecklists(params?: {
  department_id?: string;
  mode?: ChecklistCreationMode;
  enabled?: boolean;
}): Promise<ChecklistSummaryResponse[]> {
  const { data } = await apiClient.get<ChecklistSummaryResponse[]>('/api/checklists', {
    params,
  });
  return data;
}

export async function getChecklist(id: string): Promise<ChecklistDetailResponse> {
  const { data } = await apiClient.get<ChecklistDetailResponse>(`/api/checklists/${id}`);
  return data;
}

export async function createChecklist(
  payload: CreateChecklistPayload,
): Promise<ChecklistDetailResponse> {
  const { data } = await apiClient.post<ChecklistDetailResponse>('/api/checklists', payload);
  return data;
}

export async function updateChecklist(
  id: string,
  payload: UpdateChecklistPayload,
): Promise<ChecklistDetailResponse> {
  const { data } = await apiClient.put<ChecklistDetailResponse>(`/api/checklists/${id}`, payload);
  return data;
}

export async function setChecklistEnabled(
  id: string,
  enabled: boolean,
  version: number,
): Promise<ChecklistDetailResponse> {
  const { data } = await apiClient.patch<ChecklistDetailResponse>(`/api/checklists/${id}/enabled`, {
    enabled,
    version,
  });
  return data;
}

export async function deleteChecklist(id: string): Promise<void> {
  await apiClient.delete(`/api/checklists/${id}`);
}

export async function duplicateChecklist(
  id: string,
  payload: DuplicateChecklistPayload,
): Promise<ChecklistDetailResponse> {
  const { data } = await apiClient.post<ChecklistDetailResponse>(
    `/api/checklists/${id}/duplicate`,
    payload,
  );
  return data;
}

export async function listEligibleChecklistRecruits(id: string): Promise<RecruitOption[]> {
  const { data } = await apiClient.get<RecruitOption[]>(`/api/checklists/${id}/eligible-recruits`);
  return data;
}

export async function listChecklistRuns(id: string): Promise<ChecklistProgressDto[]> {
  const { data } = await apiClient.get<ChecklistProgressDto[]>(`/api/checklists/${id}/runs`);
  return data;
}

export async function runChecklistManually(
  checklistId: string,
  recruitId: string,
): Promise<ChecklistProgressDto> {
  const { data } = await apiClient.post<ChecklistProgressDto>(`/api/checklists/${checklistId}/runs`, {
    recruitId,
  });
  return data;
}

export async function getRecruitChecklistProgress(
  recruitId: string,
): Promise<ChecklistProgressDto[]> {
  const { data } = await apiClient.get<ChecklistProgressDto[]>(
    `/api/recruits/${recruitId}/checklist-progress`,
  );
  return data;
}
