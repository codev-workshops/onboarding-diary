import { act, renderHook } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { z } from "zod";
import { useZodForm } from "./useZodForm";

const schema = z.object({ title: z.string().min(1, "Title is required").max(10) });

describe("useZodForm", () => {
  it("reports zod validation errors", async () => {
    const { result } = renderHook(() => {
      const form = useZodForm(schema, { defaultValues: { title: "" } });
      // formState is a proxy: read errors during render to subscribe to updates.
      void form.formState.errors;
      return form;
    });

    let valid = true;
    await act(async () => {
      valid = await result.current.trigger();
    });

    expect(valid).toBe(false);
    expect(result.current.formState.errors.title?.message).toBe("Title is required");
  });
});
