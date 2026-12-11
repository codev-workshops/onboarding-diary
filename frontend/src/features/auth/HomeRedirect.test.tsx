import { waitFor } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { renderWithProviders, signInAs } from "@/test/render";
import { routerMock } from "@/test/navigation";
import { HomeRedirect } from "./HomeRedirect";
import { safeNext } from "./redirect";

describe("HomeRedirect", () => {
  it("sends anonymous users to login", async () => {
    renderWithProviders(<HomeRedirect />);
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/login"));
  });

  it("sends signed-in users to the dashboard", async () => {
    signInAs("RECRUIT");
    renderWithProviders(<HomeRedirect />);
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/dashboard"));
  });
});

describe("safeNext", () => {
  it.each([
    [null, "/dashboard"],
    ["https://evil.example", "/dashboard"],
    ["//evil.example", "/dashboard"],
    ["/\\evil.example", "/dashboard"],
    ["/\t/evil.example", "/dashboard"],
    ["/.//evil.example", "/dashboard"],
    ["/a/..//evil.example", "/dashboard"],
    ["/login?next=/x", "/dashboard"],
    ["/issues?status=OPEN", "/issues?status=OPEN"],
  ])("%s -> %s", (input, expected) => {
    expect(safeNext(input)).toBe(expected);
  });
});
