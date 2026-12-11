import createClient from "openapi-fetch";
import { session } from "@/lib/auth/session";
import type { paths } from "./schema";

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

/** Operations that never take a Bearer token (mirrors the public list in AGENTS.md / SecurityConfig). */
const PUBLIC_PATHS = new Set([
  "/api/health",
  "/api/v1/auth/login",
  "/api/v1/auth/signup",
  "/api/v1/auth/refresh",
  "/api/v1/auth/password/forgot",
  "/api/v1/auth/password/reset",
]);

/** Client without auth handling; used for the refresh call itself. */
export const publicClient = createClient<paths>({
  baseUrl,
  // Resolve fetch per request so MSW (and other interceptors) patched after import are honoured.
  fetch: (request) => globalThis.fetch(request),
});

let refreshing: Promise<boolean> | null = null;

/** Exchanges the stored refresh token for new tokens; concurrent callers share one request. */
export function refreshSession(): Promise<boolean> {
  refreshing ??= (async () => {
    const refreshToken = session.getRefreshToken();
    if (!refreshToken) return false;
    try {
      const { data } = await publicClient.POST("/api/v1/auth/refresh", { body: { refreshToken } });
      if (!data) return false;
      session.save(data);
      return true;
    } catch {
      return false;
    }
  })().finally(() => {
    refreshing = null;
  });
  return refreshing;
}

function withBearer(request: Request) {
  const token = session.getAccessToken();
  if (token) request.headers.set("Authorization", `Bearer ${token}`);
  return request;
}

/** Adds the Bearer token; on 401 refreshes once and retries, otherwise expires the session. */
export async function authFetch(request: Request): Promise<Response> {
  if (PUBLIC_PATHS.has(new URL(request.url).pathname)) return globalThis.fetch(request);

  const hadSession = session.hasTokens();
  const retry = request.clone();
  const response = await globalThis.fetch(withBearer(request));
  if (response.status !== 401 || !hadSession) return response;

  if (await refreshSession()) return globalThis.fetch(withBearer(retry));
  session.expire();
  return response;
}

/**
 * Typed API client generated from docs/openapi.yaml (`npm run generate:api`).
 * Requests go to same-origin `/api/*`; Next.js rewrites them to the backend (see next.config.ts).
 */
export const apiClient = createClient<paths>({
  baseUrl,
  // authFetch resolves globalThis.fetch per request, so MSW patched after import still intercepts.
  fetch: (request) => authFetch(request),
});
