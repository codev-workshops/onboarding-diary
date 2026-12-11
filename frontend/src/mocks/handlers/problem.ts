import { HttpResponse } from "msw";
import type { components } from "@/lib/api/schema";

type FieldError = components["schemas"]["FieldError"];

const TITLES: Record<number, string> = {
  400: "Bad Request",
  401: "Unauthorized",
  403: "Forbidden",
  404: "Not Found",
  409: "Conflict",
};

/** RFC 9457 error response, shaped like the backend's GlobalExceptionHandler output. */
export function problem(status: number, detail: string, errors?: FieldError[]) {
  return HttpResponse.json(
    { type: "about:blank", title: TITLES[status] ?? "Error", status, detail, ...(errors ? { errors } : {}) },
    { status, headers: { "Content-Type": "application/problem+json" } },
  );
}
