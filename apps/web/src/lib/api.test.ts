import { describe, expect, it } from 'vitest';
import { apiError, mockApi } from '../test/mock-api';
import { ApiError, apiRequest, getAccessToken, login, refreshAccessToken } from './api';
import { safeNextPath } from './redirect';

describe('api client', () => {
  it('shares one refresh request between concurrent callers', async () => {
    let resolve!: (res: Response) => void;
    const api = mockApi({ 'POST /auth/refresh': () => new Promise((r) => (resolve = r)) });

    const first = refreshAccessToken();
    const second = refreshAccessToken();
    await Promise.resolve();
    resolve(Response.json({ accessToken: 'shared' }));

    expect(await Promise.all([first, second])).toEqual(['shared', 'shared']);
    expect(api.callsTo('POST /auth/refresh')).toHaveLength(1);
    expect(getAccessToken()).toBe('shared');
  });

  it('does not try to refresh when login itself is rejected', async () => {
    const api = mockApi({
      'POST /auth/login': () => apiError(401, 'UNAUTHENTICATED', 'Invalid email or password'),
    });
    await expect(login({ email: 'a@b.co', password: 'x' })).rejects.toMatchObject({
      status: 401,
      code: 'UNAUTHENTICATED',
      message: 'Invalid email or password',
    });
    expect(api.callsTo('POST /auth/refresh')).toHaveLength(0);
  });

  it('turns non-envelope failures and network errors into ApiError', async () => {
    mockApi({ 'GET /boom': () => new Response('<html>', { status: 502 }) });
    await expect(apiRequest('/boom', { auth: false })).rejects.toMatchObject({
      status: 502,
      code: 'INTERNAL_ERROR',
    });

    mockApi({ 'GET /down': () => Promise.reject(new TypeError('Failed to fetch')) });
    const error = await apiRequest('/down', { auth: false }).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ code: 'NETWORK_ERROR' });
  });
});

describe('safeNextPath', () => {
  it.each([
    ['/profile?tab=1', '/profile?tab=1'],
    [null, '/dashboard'],
    ['https://evil.example.com', '/dashboard'],
    ['//evil.example.com', '/dashboard'],
    ['/\\evil.example.com', '/dashboard'],
  ])('%s → %s', (next, expected) => {
    expect(safeNextPath(next)).toBe(expected);
  });
});
