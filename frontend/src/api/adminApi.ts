import { apiClient } from './client';
import type { AccountStatus, PageResponse, TwoFactorStatus, UserRole } from './types';

export interface ReferenceItem {
  id: string;
  code: string;
  name: string;
}

export interface RecruitOption {
  id: string;
  name: string;
  email: string;
  departmentId: string | null;
  departmentName: string | null;
}

export interface AdminUserItem {
  id: string;
  email: string;
  name: string;
  role: UserRole;
  accountStatus: AccountStatus;
  departmentId: string | null;
  departmentName: string | null;
  managerId: string | null;
  managerName: string | null;
  startDate: string | null;
  activeReportCount: number;
  version: number;
  createdAt: string;
  twoFactorEnrolled?: boolean;
  verificationExpiresAt?: string | null;
}

export interface AdminUserDetail {
  user: AdminUserItem;
  lastLoginAt: string | null;
  emailVerifiedAt: string | null;
  passwordChangedAt: string | null;
  temporaryPasswordPending: boolean;
  temporaryPasswordExpiresAt: string | null;
  lastSessionRevocationAt: string | null;
  twoFactor: TwoFactorStatus;
  verificationLinksSentToday: number | null;
}

export interface AdminVerificationPayload {
  code?: string;
  recoveryCode?: string;
  password?: string;
}

export async function listDepartments(): Promise<ReferenceItem[]> {
  const res = await apiClient.get<ReferenceItem[]>('/api/departments');
  return res.data;
}

export async function listTaskCategories(): Promise<ReferenceItem[]> {
  const res = await apiClient.get<ReferenceItem[]>('/api/task-categories');
  return res.data;
}

export async function listRecruits(params?: { q?: string; department_id?: string }): Promise<RecruitOption[]> {
  const res = await apiClient.get<RecruitOption[]>('/api/recruits', { params });
  return res.data;
}

export async function listAdminUsers(params: {
  q?: string;
  role?: UserRole[];
  status?: AccountStatus[];
  department_id?: string;
  page?: number;
  size?: number;
}): Promise<PageResponse<AdminUserItem>> {
  const query: Record<string, string | number> = {
    page: params.page ?? 0,
    size: params.size ?? 20,
  };
  if (params.q && params.q.trim()) query.q = params.q.trim();
  if (params.role && params.role.length > 0) query.role = params.role.join(',');
  if (params.status && params.status.length > 0) query.status = params.status.join(',');
  if (params.department_id) query.department_id = params.department_id;

  const res = await apiClient.get<PageResponse<AdminUserItem>>('/api/admin/users', { params: query });
  return res.data;
}

export async function updateAdminUser(
  id: string,
  payload: { role: UserRole; departmentId: string | null; managerId: string | null; version: number },
): Promise<AdminUserItem> {
  const res = await apiClient.patch<AdminUserItem>(`/api/admin/users/${id}`, payload);
  return res.data;
}

export async function disableAdminUser(
  id: string,
  payload: { version: number; replacementManagerId?: string | null },
): Promise<AdminUserItem> {
  const res = await apiClient.post<AdminUserItem>(`/api/admin/users/${id}/disable`, payload);
  return res.data;
}

export async function enableAdminUser(id: string, payload: { version: number }): Promise<AdminUserItem> {
  const res = await apiClient.post<AdminUserItem>(`/api/admin/users/${id}/enable`, payload);
  return res.data;
}

export async function resetUserTwoFactor(
  userId: string,
  payload: AdminVerificationPayload,
): Promise<void> {
  await apiClient.post(`/api/admin/users/${userId}/totp/reset`, payload);
}

export async function getAdminUser(id: string): Promise<AdminUserDetail> {
  const res = await apiClient.get<AdminUserDetail>(`/api/admin/users/${id}`);
  return res.data;
}

export async function resendUserVerification(id: string): Promise<void> {
  await apiClient.post(`/api/admin/users/${id}/resend-verification`);
}

export async function deleteUnverifiedUser(id: string): Promise<void> {
  await apiClient.delete(`/api/admin/users/${id}`);
}

export async function setTemporaryPassword(
  id: string,
  payload: AdminVerificationPayload & { newPassword: string },
): Promise<void> {
  await apiClient.post(`/api/admin/users/${id}/password`, payload);
}
