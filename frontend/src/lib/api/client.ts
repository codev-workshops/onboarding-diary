import createClient from "openapi-fetch";
import type { paths } from "./schema";

/**
 * Typed API client generated from docs/openapi.yaml (`npm run generate:api`).
 * Requests go to same-origin `/api/*`; Next.js rewrites them to the backend (see next.config.ts).
 */
export const apiClient = createClient<paths>({
  baseUrl:
    typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin,
  // Resolve fetch per request so MSW (and other interceptors) patched after import are honoured.
  fetch: (request) => globalThis.fetch(request),
});
