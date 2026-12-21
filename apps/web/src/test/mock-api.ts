import type { ApiErrorCode, ApiErrorDetail, PublicUser } from '@onboarding-diary/shared';
import { shiftIsoDate, todayIso } from '@onboarding-diary/shared';
import { vi } from 'vitest';

export interface ApiCall {
  method: string;
  path: string;
  /** Query string without the leading `?`. */
  query: string;
  auth: string | null;
  body: unknown;
}

type Handler = (call: ApiCall) => Response | Promise<Response>;

/** Stubs `fetch` with handlers keyed by `"METHOD /path"` (relative to `/api/v1`). */
export function mockApi(handlers: Record<string, Handler>) {
  const calls: ApiCall[] = [];
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: string, init: RequestInit = {}) => {
      const url = new URL(input, 'http://localhost');
      const path = url.pathname.replace(/^\/api\/v1/, '');
      const call: ApiCall = {
        method: init.method ?? 'GET',
        path,
        query: url.searchParams.toString(),
        auth: new Headers(init.headers).get('Authorization'),
        body: typeof init.body === 'string' ? JSON.parse(init.body) : undefined,
      };
      calls.push(call);
      const handler = handlers[`${call.method} ${path}`];
      return handler ? handler(call) : apiError(404, 'NOT_FOUND', 'Not found');
    }),
  );
  return { calls, callsTo: (key: string) => calls.filter((c) => `${c.method} ${c.path}` === key) };
}

export function apiError(
  status: number,
  code: ApiErrorCode,
  message: string,
  details?: ApiErrorDetail[],
): Response {
  return Response.json({ error: { code, message, details } }, { status });
}

const startDate = shiftIsoDate(todayIso(), { days: -14 });

export const RECRUIT: PublicUser = {
  id: '11111111-1111-4111-8111-111111111111',
  email: 'recruit@onboarding.local',
  name: 'Nimal Silva',
  role: 'RECRUIT',
  department: 'Engineering',
  startDate,
  isActive: true,
  manager: { id: '22222222-2222-4222-8222-222222222222', name: 'Maya Perera' },
};

export const MANAGER: PublicUser = {
  id: '22222222-2222-4222-8222-222222222222',
  email: 'manager@onboarding.local',
  name: 'Maya Perera',
  role: 'MANAGER',
  department: 'Engineering',
  startDate,
  isActive: true,
  manager: null,
};

/** A JWT-shaped (unsigned) access token for `user`; `label` makes each one distinct. */
export function tokenFor(user: PublicUser, label: string | number = 1): string {
  const payload = btoa(JSON.stringify({ sub: user.id, label })).replace(/=+$/, '');
  return `header.${payload}.signature`;
}

/** Handlers for a browser that already has a valid refresh cookie for `user`. */
export function signedIn(user: PublicUser, accessToken = 'access-1') {
  return {
    'POST /auth/refresh': () => Response.json({ accessToken }),
    'GET /me': () => Response.json({ data: user }),
  };
}

export const signedOut = {
  'POST /auth/refresh': () => apiError(401, 'UNAUTHENTICATED', 'Session expired'),
};
