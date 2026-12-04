import { apiClient } from './client';
import type { AccountStatus, PageResponse, TwoFactorStatus, UserRole } from './types';

export interface ReferenceItem {
  id: string;
  code: string;
  name: string;
  active?: boolean;
  departmentId?: string | null;
}

export interface AdminDepartment {
  id: string;
  code: string;
  name: string;
  active: boolean;
  userCount: number;
  inUse: boolean;
  version: number;
  updatedAt: string;
}

export interface AdminTaskCategory {
  id: string;
  code: string;
  name: string;
  departmentId: string | null;
  departmentName: string | null;
  departmentActive: boolean;
  active: boolean;
  taskCount: number;
  version: number;
  updatedAt: string;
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

/** Active departments; `includeInactive` for filters, where inactive ones stay reachable. */
export async function listDepartments(includeInactive = false): Promise<ReferenceItem[]> {
  const res = await apiClient.get<ReferenceItem[]>('/api/departments', {
    params: includeInactive ? { include_inactive: true } : undefined,
  });
  return res.data;
}

/** Categories the caller may pick for a task; `includeInactive` returns all of them, for filters. */
export async function listTaskCategories(
  includeInactive = false,
  departmentId?: string | null,
): Promise<ReferenceItem[]> {
  const params: Record<string, string | boolean> = {};
  if (includeInactive) params.include_inactive = true;
  if (departmentId) params.department_id = departmentId;
  const res = await apiClient.get<ReferenceItem[]>('/api/task-categories', {
    params: Object.keys(params).length > 0 ? params : undefined,
  });
  return res.data;
}

export async function listAdminDepartments(params: {
  q?: string;
  active?: boolean;
  page: number;
  size: number;
}): Promise<PageResponse<AdminDepartment>> {
  const res = await apiClient.get<PageResponse<AdminDepartment>>('/api/admin/departments', { params });
  return res.data;
}

export async function createDepartment(body: { code: string; name: string }): Promise<AdminDepartment> {
  const res = await apiClient.post<AdminDepartment>('/api/admin/departments', body);
  return res.data;
}

export async function updateDepartment(id: string, body: { name: string; version: number }): Promise<AdminDepartment> {
  const res = await apiClient.patch<AdminDepartment>(`/api/admin/departments/${id}`, body);
  return res.data;
}

export async function setDepartmentActive(id: string, active: boolean): Promise<AdminDepartment> {
  const res = await apiClient.post<AdminDepartment>(
    `/api/admin/departments/${id}/${active ? 'reactivate' : 'deactivate'}`,
  );
  return res.data;
}

export async function deleteDepartment(id: string): Promise<void> {
  await apiClient.delete(`/api/admin/departments/${id}`);
}

export async function listAdminTaskCategories(params: {
  q?: string;
  department_id?: string;
  global?: boolean;
  active?: boolean;
  page: number;
  size: number;
}): Promise<PageResponse<AdminTaskCategory>> {
  const res = await apiClient.get<PageResponse<AdminTaskCategory>>('/api/admin/task-categories', { params });
  return res.data;
}

export async function createTaskCategory(body: {
  code: string;
  name: string;
  departmentId: string | null;
}): Promise<AdminTaskCategory> {
  const res = await apiClient.post<AdminTaskCategory>('/api/admin/task-categories', body);
  return res.data;
}

export async function updateTaskCategory(
  id: string,
  body: { name: string; departmentId: string | null; version: number },
): Promise<AdminTaskCategory> {
  const res = await apiClient.patch<AdminTaskCategory>(`/api/admin/task-categories/${id}`, body);
  return res.data;
}

export async function setTaskCategoryActive(id: string, active: boolean): Promise<AdminTaskCategory> {
  const res = await apiClient.post<AdminTaskCategory>(
    `/api/admin/task-categories/${id}/${active ? 'reactivate' : 'deactivate'}`,
  );
  return res.data;
}

export async function deleteTaskCategory(id: string): Promise<void> {
  await apiClient.delete(`/api/admin/task-categories/${id}`);
}

export async function listRecruits(params?: {
  q?: string;
  department_id?: string;
  assignable?: boolean;
  current_only?: boolean;
}): Promise<RecruitOption[]> {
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
