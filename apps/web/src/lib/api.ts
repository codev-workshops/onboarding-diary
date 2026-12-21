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
/** Who this tab is signed in as; a refreshed token for anyone else is not used. */
let sessionUserId: string | null = null;
let sessionExpiredHandler: (() => void) | null = null;

export function getAccessToken(): string | null {
  return accessToken;
}

export function clearAccessToken(): void {
  accessToken = null;
  sessionUserId = null;
}

function startSession(token: string, user: PublicUser): PublicUser {
  accessToken = token;
  sessionUserId = user.id;
  return user;
}

/** Reads `sub` without verifying the signature; the API verifies the token on every request. */
function tokenSubject(token: string): string | null {
  try {
    const payload = token.split('.')[1]!.replace(/-/g, '+').replace(/_/g, '/');
    const { sub } = JSON.parse(atob(payload)) as { sub?: unknown };
    return typeof sub === 'string' ? sub : null;
  } catch {
    return null;
  }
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
    const token = res.ok ? RefreshResponse.parse(await res.json()).accessToken : null;
    // The cookie is shared by all tabs, so another tab may have logged in as someone else since.
    // Retrying this tab's requests with that account's token would act on the wrong account.
    const sameUser = token && (sessionUserId === null || tokenSubject(token) === sessionUserId);
    accessToken = sameUser ? token : null;
    if (!sameUser) sessionUserId = null;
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
  const headers: Record<string, string> = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await authorizedSend(
    path,
    { method, headers, body: body === undefined ? undefined : JSON.stringify(body) },
    auth,
  );
  if (!schema || res.status === 204) return undefined as T;
  return schema.parse(await res.json());
}

/** A file from the API, with the name from its `Content-Disposition` header. */
export async function apiDownload(path: string): Promise<{ blob: Blob; filename: string | null }> {
  const res = await authorizedSend(path, { method: 'GET', headers: {} }, true);
  const disposition = res.headers.get('Content-Disposition') ?? '';
  return { blob: await res.blob(), filename: /filename="([^"]+)"/.exec(disposition)?.[1] ?? null };
}

/** Sends with the access token (when `auth`), refreshing it once on a 401; throws on errors. */
async function authorizedSend(
  path: string,
  init: RequestInit & { headers: Record<string, string> },
  auth: boolean,
): Promise<Response> {
  const attempt = () =>
    send(path, {
      ...init,
      headers: {
        ...init.headers,
        ...(auth && accessToken && { Authorization: `Bearer ${accessToken}` }),
      },
    });

  let res = await attempt();
  if (auth && res.status === 401) {
    if (await refreshAccessToken()) res = await attempt();
    if (res.status === 401) {
      accessToken = null;
      sessionExpiredHandler?.();
    }
  }
  if (!res.ok) throw await toApiError(res);
  return res;
}

export async function login(body: LoginRequest): Promise<PublicUser> {
  const res = await apiRequest('/auth/login', {
    method: 'POST',
    body,
    schema: AuthResponse,
    auth: false,
  });
  return startSession(res.accessToken, res.user);
}

export async function signup(body: SignupRequest): Promise<PublicUser> {
  const res = await apiRequest('/auth/signup', {
    method: 'POST',
    body,
    schema: AuthResponse,
    auth: false,
  });
  return startSession(res.accessToken, res.user);
}

/** Restores a session from the refresh cookie on page load; `null` when there is none. */
export async function restoreSession(): Promise<PublicUser | null> {
  const token = await refreshAccessToken();
  if (!token) return null;
  return startSession(token, (await apiRequest('/me', { schema: MeResponse })).data);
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
