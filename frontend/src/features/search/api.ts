import createClient from "openapi-fetch";
import { authFetch } from "@/lib/api/client";
import type { ProblemDetail } from "@/lib/api/errors";
import { unwrap } from "@/lib/api/errors";
import type { SearchParams, SearchResponse } from "./types";

interface SearchQueryParams {
  q: string;
  types?: string;
  from?: string;
  to?: string;
  limitPerType?: number;
}

/** OpenAPI-shaped path matching GET /api/v1/search. */
export interface SearchPaths {
  "/api/v1/search": {
    get: {
      parameters: {
        query: SearchQueryParams;
      };
      responses: {
        200: { content: { "application/json": SearchResponse } };
        400: { content: { "application/problem+json": ProblemDetail } };
        401: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
}

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

export const searchClient = createClient<SearchPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

export function searchDiary(params: SearchParams, signal?: AbortSignal): Promise<SearchResponse> {
  const query: SearchQueryParams = {
    q: params.q,
    ...(params.types && params.types.length > 0 ? { types: params.types.join(",") } : {}),
    ...(params.from ? { from: params.from } : {}),
    ...(params.to ? { to: params.to } : {}),
    ...(params.limitPerType !== undefined ? { limitPerType: params.limitPerType } : {}),
  };

  return unwrap(searchClient.GET("/api/v1/search", { params: { query }, signal }));
}
