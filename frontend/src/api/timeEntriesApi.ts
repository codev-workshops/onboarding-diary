import { apiClient } from './client';

export interface TimeEntry {
  id: string;
  authorId: string;
  authorName: string;
  entryDate: string;
  minutes: number;
  note: string | null;
  canModify: boolean;
  version: number;
  createdAt: string;
}

export interface TimeEntryPayload {
  entryDate: string;
  minutes: number;
  note?: string;
}

export async function listTimeEntries(taskId: string): Promise<TimeEntry[]> {
  const { data } = await apiClient.get<TimeEntry[]>(`/api/tasks/${taskId}/time-entries`);
  return data;
}

export async function addTimeEntry(taskId: string, payload: TimeEntryPayload): Promise<TimeEntry> {
  const { data } = await apiClient.post<TimeEntry>(`/api/tasks/${taskId}/time-entries`, payload);
  return data;
}

export async function updateTimeEntry(id: string, payload: TimeEntryPayload & { version: number }): Promise<TimeEntry> {
  const { data } = await apiClient.patch<TimeEntry>(`/api/time-entries/${id}`, payload);
  return data;
}

export async function deleteTimeEntry(id: string, version: number): Promise<void> {
  await apiClient.delete(`/api/time-entries/${id}`, { params: { version } });
}

/** e.g. 90 -> "1h 30m", 45 -> "45m", 0 -> "0m". */
export function formatMinutes(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return `${rest}m`;
  return rest === 0 ? `${hours}h` : `${hours}h ${rest}m`;
}
