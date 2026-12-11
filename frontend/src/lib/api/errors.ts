import type { FieldValues, Path, UseFormSetError } from "react-hook-form";
import type { components } from "./schema";

export type ProblemDetail = components["schemas"]["ProblemDetail"];

/** A non-2xx API response carrying its RFC 9457 problem body. */
export class ApiError extends Error {
  readonly status: number;
  readonly problem: ProblemDetail | undefined;

  constructor(status: number, problem?: ProblemDetail) {
    super(problem?.detail ?? `Request failed with status ${status}`);
    this.name = "ApiError";
    this.status = status;
    this.problem = problem;
  }

  get fieldErrors() {
    return this.problem?.errors ?? [];
  }
}

type FetchResult<T> = { data?: T; error?: unknown; response: Response };

/** Returns `data` for 2xx responses (undefined for 204) and throws {@link ApiError} otherwise. */
export async function unwrap<T>(request: Promise<FetchResult<T>>): Promise<T> {
  const { data, error, response } = await request;
  if (!response.ok) {
    const problem = error && typeof error === "object" ? (error as ProblemDetail) : undefined;
    throw new ApiError(response.status, problem);
  }
  return data as T;
}

export const GENERIC_ERROR = "Something went wrong. Please try again.";

export function errorMessage(error: unknown, fallback = GENERIC_ERROR) {
  return error instanceof ApiError ? error.message : fallback;
}

/** Shows server-side field errors under the matching form fields; returns true if any were applied. */
export function applyFieldErrors<T extends FieldValues>(
  error: unknown,
  setError: UseFormSetError<T>,
  fields: Path<T>[],
) {
  if (!(error instanceof ApiError)) return false;
  let applied = false;
  for (const fieldError of error.fieldErrors) {
    const field = fields.find((name) => name === fieldError.field);
    if (field) {
      setError(field, { type: "server", message: fieldError.message });
      applied = true;
    }
  }
  return applied;
}
