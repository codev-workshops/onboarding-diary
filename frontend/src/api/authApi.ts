import { apiClient } from './client';
import type { UserProfile } from './types';

export interface AuthResponse {
  token: string;
  user: UserProfile;
}

export async function signup(payload: { name: string; email: string; password: string }): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/auth/signup', payload);
  return res.data;
}

export async function login(payload: { email: string; password: string }): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/auth/login', payload);
  return res.data;
}

export async function updateProfile(payload: {
  name: string;
  startDate: string | null;
  version: number;
}): Promise<UserProfile> {
  const res = await apiClient.patch<UserProfile>('/api/account/me', payload);
  return res.data;
}

export async function changePassword(payload: {
  currentPassword: string;
  newPassword: string;
}): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/account/change-password', payload);
  return res.data;
}

export async function revokeAllSessions(): Promise<void> {
  await apiClient.post('/api/account/revoke-sessions');
}
