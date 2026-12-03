import { apiClient } from './client';
import type { PageResponse } from './types';

export type AdminNotificationType = 'EMAIL_DELIVERY_FAILURE' | 'SMTP_CONNECTIVITY_FAILURE';

export interface AdminNotification {
  id: string;
  type: AdminNotificationType;
  description: string;
  createdAt: string;
  acknowledgedAt: string | null;
  acknowledgedById: string | null;
  acknowledgedByName: string | null;
}

/** Fired after any notification change so the nav badge refreshes immediately. */
export const NOTIFICATIONS_CHANGED_EVENT = 'admin-notifications-changed';

export function notifyNotificationsChanged(): void {
  window.dispatchEvent(new Event(NOTIFICATIONS_CHANGED_EVENT));
}

export async function listNotifications(params: {
  acknowledged?: boolean;
  page?: number;
  size?: number;
}): Promise<PageResponse<AdminNotification>> {
  const query: Record<string, string | number | boolean> = {
    page: params.page ?? 0,
    size: params.size ?? 20,
  };
  if (params.acknowledged !== undefined) query.acknowledged = params.acknowledged;
  const res = await apiClient.get<PageResponse<AdminNotification>>('/api/admin/notifications', {
    params: query,
  });
  return res.data;
}

export async function countUnacknowledgedNotifications(): Promise<number> {
  const page = await listNotifications({ acknowledged: false, page: 0, size: 1 });
  return page.totalElements;
}

export async function acknowledgeNotification(id: string): Promise<AdminNotification> {
  const res = await apiClient.post<AdminNotification>(`/api/admin/notifications/${id}/acknowledge`);
  return res.data;
}

export async function acknowledgeAllNotifications(): Promise<{ acknowledged: number }> {
  const res = await apiClient.post<{ acknowledged: number }>('/api/admin/notifications/acknowledge-all');
  return res.data;
}

export async function deleteNotification(id: string): Promise<void> {
  await apiClient.delete(`/api/admin/notifications/${id}`);
}
