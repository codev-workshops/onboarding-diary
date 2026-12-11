import { fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it, vi } from "vitest";
import { server } from "@/mocks/server";
import { routerMock } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import { GlobalSearchBox } from "./GlobalSearchBox";

describe("GlobalSearchBox", () => {
  it("renders nothing when signed out", async () => {
    renderWithProviders(<GlobalSearchBox />);
    await waitFor(() => expect(screen.queryByTestId("global-search-input")).not.toBeInTheDocument());
  });

  it.each(["RECRUIT", "MANAGER", "ADMIN"] as const)("is visible for %s", async (role) => {
    signInAs(role);
    renderWithProviders(<GlobalSearchBox />);
    expect(await screen.findByTestId("global-search-input")).toBeInTheDocument();
  });

  it("does not query when input has fewer than 2 characters", async () => {
    const user = userEvent.setup();
    const requestSpy = vi.fn();
    server.use(
      http.get("*/api/v1/search", () => {
        requestSpy();
        return HttpResponse.json({ query: "", from: null, to: null, totalMatches: 0, groups: [] });
      }),
    );

    signInAs("RECRUIT");
    renderWithProviders(<GlobalSearchBox />);

    const input = await screen.findByTestId("global-search-input");
    await user.type(input, "V");
    expect(screen.getByTestId("global-search-popover")).toBeInTheDocument();
    expect(screen.getByTestId("global-search-hint")).toBeInTheDocument();

    await new Promise((resolve) => setTimeout(resolve, 350));
    expect(requestSpy).not.toHaveBeenCalled();
  });

  it("debounces search, shows grouped highlighted results, filters by chip, and navigates on click", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    renderWithProviders(<GlobalSearchBox />);

    const input = await screen.findByTestId("global-search-input");
    await user.type(input, "VPN");

    expect(await screen.findByTestId("search-group-TASK")).toBeInTheDocument();
    expect(screen.getByTestId("search-group-ISSUE")).toBeInTheDocument();
    expect(screen.getByTestId("search-group-NOTE")).toBeInTheDocument();
    expect(screen.getAllByTestId("search-highlight").length).toBeGreaterThan(0);

    // Filter to ISSUE only via quick chip
    await user.click(screen.getByTestId("search-chip-ISSUE"));
    await waitFor(() => {
      expect(screen.queryByTestId("search-group-TASK")).not.toBeInTheDocument();
      expect(screen.getByTestId("search-group-ISSUE")).toBeInTheDocument();
    });

    // Click result -> navigates and closes popover
    await user.click(screen.getByTestId("search-hit-ISSUE-101"));
    expect(routerMock.push).toHaveBeenCalledWith("/issues/101");
    expect(screen.queryByTestId("global-search-popover")).not.toBeInTheDocument();
  });

  it("navigates to /search?q=... on Enter and View all results click", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    renderWithProviders(<GlobalSearchBox />);

    const input = await screen.findByTestId("global-search-input");
    await user.type(input, "VPN");
    expect(await screen.findByTestId("global-search-view-all")).toBeInTheDocument();

    await user.click(screen.getByTestId("global-search-view-all"));
    expect(routerMock.push).toHaveBeenCalledWith("/search?q=VPN");
    expect(screen.queryByTestId("global-search-popover")).not.toBeInTheDocument();

    await user.click(input);
    await user.keyboard("{Enter}");
    expect(routerMock.push).toHaveBeenLastCalledWith("/search?q=VPN");
  });

  it("focuses on Ctrl+K / Cmd+K and closes popover on Escape", async () => {
    signInAs("RECRUIT");
    renderWithProviders(<GlobalSearchBox />);

    const input = await screen.findByTestId("global-search-input");
    expect(document.activeElement).not.toBe(input);

    fireEvent.keyDown(window, { key: "k", ctrlKey: true });
    expect(document.activeElement).toBe(input);
    expect(screen.getByTestId("global-search-popover")).toBeInTheDocument();

    fireEvent.keyDown(window, { key: "Escape" });
    expect(screen.queryByTestId("global-search-popover")).not.toBeInTheDocument();
  });

  it("shows empty state when no results match", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    renderWithProviders(<GlobalSearchBox />);

    const input = await screen.findByTestId("global-search-input");
    await user.type(input, "zzzznotfound");

    expect(await screen.findByTestId("global-search-empty")).toHaveTextContent("No results");
  });

  it("shows empty state when backend returns only zero-hit groups", async () => {
    const user = userEvent.setup();
    server.use(
      http.get("*/api/v1/search", () =>
        HttpResponse.json({
          query: "zero",
          from: null,
          to: null,
          totalMatches: 0,
          groups: [
            { type: "TASK", totalCount: 0, items: [] },
            { type: "ISSUE", totalCount: 0, items: [] },
            { type: "FEEDBACK", totalCount: 0, items: [] },
            { type: "NOTE", totalCount: 0, items: [] },
          ],
        }),
      ),
    );

    signInAs("RECRUIT");
    renderWithProviders(<GlobalSearchBox />);

    const input = await screen.findByTestId("global-search-input");
    await user.type(input, "zero");

    expect(await screen.findByTestId("global-search-empty")).toHaveTextContent("No results");
    expect(screen.queryByTestId("search-group-TASK")).not.toBeInTheDocument();
  });

  it("shows error state when API fails", async () => {
    const user = userEvent.setup();
    server.use(
      http.get("*/api/v1/search", () =>
        HttpResponse.json(
          { title: "Internal Server Error", status: 500, detail: "Search unavailable." },
          { status: 500 },
        ),
      ),
    );

    signInAs("RECRUIT");
    renderWithProviders(<GlobalSearchBox />);

    const input = await screen.findByTestId("global-search-input");
    await user.type(input, "VPN");

    expect(await screen.findByTestId("global-search-error")).toHaveTextContent("Search unavailable.");
  });
});
