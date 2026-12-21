import {
  ApiErrorBody,
  type ApiErrorCode,
  type ApiErrorDetail,
  AuthResponse,
  type ChangePasswordRequest,
  type LoginRequest,
  MeResponse,
  type PublicUser,
  RefreshResponse,
  type SignupRequest,
  type UpdateMeRequest,
} from '@onboarding-diary/shared';
import type { z } from 'zod';

export const API_BASE = '/api/v1';

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: ApiErrorCode | 'NETWORK_ERROR',
    message: string,
    readonly details: ApiErrorDetail[] = [],
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

// The access token lives only in memory; the refresh token is an httpOnly cookie.
let accessToken: string | null = null;
let sessionExpiredHandler: (() => void) | null = null;

export function getAccessToken(): string | null {
  return accessToken;
}

export function clearAccessToken(): void {
  accessToken = null;
}

/** Called when a request is rejected and the session can't be refreshed. */
export function onSessionExpired(handler: () => void): () => void {
  sessionExpiredHandler = handler;
  return () => {
    if (sessionExpiredHandler === handler) sessionExpiredHandler = null;
  };
}

async function send(path: string, init: RequestInit): Promise<Response> {
  try {
    return await fetch(`${API_BASE}${path}`, { credentials: 'same-origin', ...init });
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', 'Cannot reach the server. Check your connection.');
  }
}

async function toApiError(res: Response): Promise<ApiError> {
  const parsed = ApiErrorBody.safeParse(await res.json().catch(() => null));
  if (!parsed.success) {
    return new ApiError(res.status, 'INTERNAL_ERROR', `Request failed (HTTP ${res.status})`);
  }
  const { code, message, details } = parsed.data.error;
  return new ApiError(res.status, code, message, details);
}

// Serialised across tabs too: refreshing twice with the same cookie looks like token theft to the
// API (replay detection), which would end every session.
function withRefreshLock<T>(fn: () => Promise<T>): Promise<T> {
  return typeof navigator !== 'undefined' && navigator.locks
    ? navigator.locks.request('onboarding-diary:refresh', fn)
    : fn();
}

let refreshing: Promise<string | null> | null = null;

/** Exchanges the refresh cookie for a new access token; concurrent callers share one request. */
export function refreshAccessToken(): Promise<string | null> {
  refreshing ??= withRefreshLock(async () => {
    const res = await send('/auth/refresh', { method: 'POST' });
    accessToken = res.ok ? RefreshResponse.parse(await res.json()).accessToken : null;
    return accessToken;
  }).finally(() => {
    refreshing = null;
  });
  return refreshing;
}

interface RequestOptions<T> {
  method?: 'GET' | 'POST' | 'PATCH' | 'DELETE';
  body?: unknown;
  schema?: z.ZodType<T>;
  /** Send the access token and refresh it once on a 401 (default `true`). */
  auth?: boolean;
}

export async function apiRequest<T = void>(
  path: string,
  { method = 'GET', body, schema, auth = true }: RequestOptions<T> = {},
): Promise<T> {
  const attempt = () => {
    const headers: Record<string, string> = {};
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (auth && accessToken) headers.Authorization = `Bearer ${accessToken}`;
    return send(path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  };

  let res = await attempt();
  if (auth && res.status === 401) {
    if (await refreshAccessToken()) res = await attempt();
    if (res.status === 401) {
      accessToken = null;
      sessionExpiredHandler?.();
    }
  }
  if (!res.ok) throw await toApiError(res);
  if (!schema || res.status === 204) return undefined as T;
  return schema.parse(await res.json());
}

export async function login(body: LoginRequest): Promise<PublicUser> {
  const res = await apiRequest('/auth/login', {
    method: 'POST',
    body,
    schema: AuthResponse,
    auth: false,
  });
  accessToken = res.accessToken;
  return res.user;
}

export async function signup(body: SignupRequest): Promise<PublicUser> {
  const res = await apiRequest('/auth/signup', {
    method: 'POST',
    body,
    schema: AuthResponse,
    auth: false,
  });
  accessToken = res.accessToken;
  return res.user;
}

/** Restores a session from the refresh cookie on page load; `null` when there is none. */
export async function restoreSession(): Promise<PublicUser | null> {
  if (!(await refreshAccessToken())) return null;
  return (await apiRequest('/me', { schema: MeResponse })).data;
}

/**
 * Throws if the server can't be reached: only the server can clear the httpOnly refresh cookie,
 * so the session is kept and the user can retry instead of believing they are logged out.
 */
export async function logout(): Promise<void> {
  await apiRequest('/auth/logout', { method: 'POST', auth: false });
  clearAccessToken();
}

export async function updateMe(body: UpdateMeRequest): Promise<PublicUser> {
  return (await apiRequest('/me', { method: 'PATCH', body, schema: MeResponse })).data;
}

/** Other sessions are signed out; this one continues with the returned access token. */
export async function changePassword(body: ChangePasswordRequest): Promise<void> {
  const res = await apiRequest('/me/password', { method: 'POST', body, schema: RefreshResponse });
  accessToken = res.accessToken;
}
