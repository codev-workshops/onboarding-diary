import { http, HttpResponse } from "msw";
import type { components } from "@/lib/api/schema";

type HealthResponse = components["schemas"]["HealthResponse"];

/** Mock handlers mirror docs/openapi.yaml so the UI can run without the backend. */
export const handlers = [http.get("*/api/health", () => HttpResponse.json<HealthResponse>({ status: "UP" }))];
