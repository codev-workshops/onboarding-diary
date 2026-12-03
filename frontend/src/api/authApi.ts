import { apiClient } from './client';
import type { UserProfile } from './types';

export type AuthStatus = 'AUTHENTICATED' | 'TOTP_REQUIRED' | 'ENROLLMENT_REQUIRED' | 'PASSWORD_CHANGE_REQUIRED';

export interface AuthResponse {
  status?: AuthStatus;
  token: string;
  user: UserProfile;
  challengeToken?: string;
  challengeExpiresAt?: string;
  recoveryCodes?: string[];
  recoveryCodesRemaining?: number;
}

export interface TotpSetup {
  otpauthUri: string;
  manualKey: string;
  expiresAt: string;
}

/** A TOTP code or a recovery code; exactly one is sent. */
export interface VerificationPayload {
  code?: string;
  recoveryCode?: string;
}

export async function signup(payload: { name: string; email: string; password: string }): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/auth/signup', payload);
  return res.data;
}

export async function login(payload: { email: string; password: string }): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/auth/login', payload);
  return res.data;
}

export async function verifyLogin(payload: VerificationPayload & { challengeToken: string }): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/auth/login/verify', payload);
  return res.data;
}

export async function startForcedEnrollment(challengeToken: string): Promise<TotpSetup> {
  const res = await apiClient.post<TotpSetup>('/api/auth/login/enrollment/start', { challengeToken });
  return res.data;
}

export async function confirmForcedEnrollment(challengeToken: string, code: string): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/auth/login/enrollment/confirm', { challengeToken, code });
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

export async function changePassword(
  payload: {
    currentPassword: string;
    newPassword: string;
  } & VerificationPayload,
): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/account/change-password', payload);
  return res.data;
}

export async function revokeAllSessions(): Promise<void> {
  await apiClient.post('/api/account/revoke-sessions');
}

export async function startTotpEnrollment(): Promise<TotpSetup> {
  const res = await apiClient.post<TotpSetup>('/api/account/totp/enrollment/start', {});
  return res.data;
}

export async function confirmTotpEnrollment(code: string): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/account/totp/enrollment/confirm', { code });
  return res.data;
}

export async function startDeviceChange(payload: VerificationPayload): Promise<TotpSetup> {
  const res = await apiClient.post<TotpSetup>('/api/account/totp/device-change/start', payload);
  return res.data;
}

export async function confirmDeviceChange(code: string): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/account/totp/device-change/confirm', { code });
  return res.data;
}

export async function regenerateRecoveryCodes(payload: VerificationPayload): Promise<string[]> {
  const res = await apiClient.post<{ recoveryCodes: string[] }>('/api/account/totp/recovery-codes/regenerate', payload);
  return res.data.recoveryCodes;
}

export async function unenrollTotp(payload: VerificationPayload): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/account/totp/unenroll', payload);
  return res.data;
}

export async function completePasswordChange(challengeToken: string, newPassword: string): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/auth/login/password-change', { challengeToken, newPassword });
  return res.data;
}

export async function getAuthOptions(): Promise<{ passwordResetAvailable: boolean }> {
  const res = await apiClient.get<{ passwordResetAvailable: boolean }>('/api/auth/options');
  return res.data;
}

export async function requestPasswordReset(email: string): Promise<string> {
  const res = await apiClient.post<{ message: string }>('/api/auth/password-reset/request', { email });
  return res.data.message;
}

export async function lookupPasswordReset(token: string): Promise<{ valid: boolean; totpRequired: boolean }> {
  const res = await apiClient.get<{ valid: boolean; totpRequired: boolean }>(
    `/api/auth/password-reset/${encodeURIComponent(token)}`,
  );
  return res.data;
}

export async function confirmPasswordReset(
  payload: { token: string; newPassword: string } & VerificationPayload,
): Promise<void> {
  await apiClient.post('/api/auth/password-reset/confirm', payload);
}

export async function verifyEmail(payload: { token: string; password: string }): Promise<AuthResponse> {
  const res = await apiClient.post<AuthResponse>('/api/account/verify-email', payload);
  return res.data;
}

export async function resendVerification(): Promise<void> {
  await apiClient.post('/api/account/resend-verification');
}
