import { http, HttpResponse } from "msw";
import type { components } from "@/lib/api/schema";

type HealthResponse = components["schemas"]["HealthResponse"];

export const healthHandlers = [http.get("*/api/health", () => HttpResponse.json<HealthResponse>({ status: "UP" }))];
