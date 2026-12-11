import { describe, expect, it, vi } from "vitest";
import { ApiError, GENERIC_ERROR, applyFieldErrors, errorMessage, unwrap } from "./errors";

describe("API errors", () => {
  it("unwrap returns data for 2xx and throws ApiError with the problem otherwise", async () => {
    await expect(unwrap(Promise.resolve({ data: 1, response: new Response(null, { status: 200 }) }))).resolves.toBe(1);
    const failure = unwrap(
      Promise.resolve({ error: { detail: "Nope", status: 409 }, response: new Response(null, { status: 409 }) }),
    );
    await expect(failure).rejects.toMatchObject({ status: 409, message: "Nope" });
  });

  it("falls back to a generic message", async () => {
    const caught: unknown = await unwrap(Promise.resolve({ response: new Response(null, { status: 500 }) })).catch(
      (e: unknown) => e,
    );
    expect(caught).toBeInstanceOf(ApiError);
    const error = caught as ApiError;
    expect(error.message).toBe("Request failed with status 500");
    expect(error.fieldErrors).toEqual([]);
    expect(errorMessage(new TypeError("Failed to fetch"))).toBe(GENERIC_ERROR);
  });

  it("applies only known field errors", () => {
    const setError = vi.fn();
    const error = new ApiError(400, {
      errors: [
        { field: "email", message: "bad" },
        { field: "other", message: "ignored" },
      ],
    });
    expect(applyFieldErrors(error, setError, ["email"])).toBe(true);
    expect(setError).toHaveBeenCalledExactlyOnceWith("email", { type: "server", message: "bad" });
    expect(applyFieldErrors(new Error("x"), setError, ["email"])).toBe(false);
  });
});
