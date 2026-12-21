import type { CookieOptions, Request, Response } from 'express';
import { API_PREFIX } from '../setup-app.js';
import type { IssuedRefreshToken } from './refresh-token.service.js';

export const REFRESH_COOKIE = 'refresh_token';

// Scoped to the auth routes so the token is never sent with ordinary API calls.
const cookieOptions = (secure: boolean): CookieOptions => ({
  httpOnly: true,
  secure,
  sameSite: 'lax',
  path: `/${API_PREFIX}/auth`,
});

export function setRefreshCookie(res: Response, token: IssuedRefreshToken, secure: boolean): void {
  res.cookie(REFRESH_COOKIE, token.token, { ...cookieOptions(secure), expires: token.expiresAt });
}

export function clearRefreshCookie(res: Response, secure: boolean): void {
  res.clearCookie(REFRESH_COOKIE, cookieOptions(secure));
}

export function readRefreshCookie(req: Request): string | undefined {
  const value: unknown = req.cookies?.[REFRESH_COOKIE];
  return typeof value === 'string' && value ? value : undefined;
}
