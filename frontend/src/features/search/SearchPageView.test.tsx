import { fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import { SearchPageView } from "./SearchPageView";

describe("SearchPageView", () => {
  it("shows prompt state when no query is provided", async () => {
    setLocation("/search");
    signInAs("RECRUIT");
    renderWithProviders(<SearchPageView />);

    expect(await screen.findByTestId("search-prompt-state")).toBeInTheDocument();
  });

  it("hydrates from URL query and renders grouped highlighted results with click-through links", async () => {
    setLocation("/search?q=VPN");
    signInAs("RECRUIT");
    renderWithProviders(<SearchPageView />);

    expect(await screen.findByTestId("search-total-count")).toHaveTextContent("3 results");
    expect(screen.getByTestId("search-group-TASK")).toBeInTheDocument();
    expect(screen.getByTestId("search-group-ISSUE")).toBeInTheDocument();
    expect(screen.getByTestId("search-group-NOTE")).toBeInTheDocument();

    expect(screen.getByTestId("search-hit-TASK-3")).toHaveAttribute("href", "/tasks?highlight=3");
    expect(screen.getByTestId("search-hit-ISSUE-101")).toHaveAttribute("href", "/issues/101");
    expect(screen.getByTestId("search-hit-NOTE-1")).toHaveAttribute("href", "/notes?highlight=1");
    expect(screen.getAllByTestId("search-highlight").length).toBeGreaterThan(0);
  });

  it("filters by entity type checkboxes and updates URL", async () => {
    const user = userEvent.setup();
    setLocation("/search?q=VPN");
    signInAs("RECRUIT");
    renderWithProviders(<SearchPageView />);

    expect(await screen.findByTestId("search-group-TASK")).toBeInTheDocument();

    await user.click(screen.getByTestId("search-filter-type-TASK"));

    await waitFor(() => {
      expect(screen.getByTestId("search-group-TASK")).toBeInTheDocument();
      expect(screen.queryByTestId("search-group-ISSUE")).not.toBeInTheDocument();
      expect(screen.queryByTestId("search-group-NOTE")).not.toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenCalledWith("/search?q=VPN&types=TASK", { scroll: false });
  });

  it("filters by date range, validates invalid range, and clears filters", async () => {
    const user = userEvent.setup();
    setLocation("/search?q=VPN");
    signInAs("RECRUIT");
    renderWithProviders(<SearchPageView />);

    expect(await screen.findByTestId("search-total-count")).toHaveTextContent("3 results");

    // Narrow to 2026-01-11..2026-01-15 -> only Task 3 (2026-01-12) matches
    fireEvent.change(screen.getByTestId("search-filter-from"), { target: { value: "2026-01-11" } });
    fireEvent.change(screen.getByTestId("search-filter-to"), { target: { value: "2026-01-15" } });

    await waitFor(() => {
      expect(screen.getByTestId("search-total-count")).toHaveTextContent("1 result");
      expect(screen.getByTestId("search-group-TASK")).toBeInTheDocument();
      expect(screen.queryByTestId("search-group-ISSUE")).not.toBeInTheDocument();
    });

    // Invalid date range
    fireEvent.change(screen.getByTestId("search-filter-from"), { target: { value: "2026-02-01" } });
    expect(await screen.findByTestId("search-date-error")).toBeInTheDocument();

    // Clear resets everything
    await user.click(screen.getByTestId("search-filter-clear"));
    expect(screen.getByTestId("search-page-input")).toHaveValue("");
    expect(screen.getByTestId("search-filter-from")).toHaveValue("");
    expect(screen.getByTestId("search-filter-to")).toHaveValue("");
    expect(screen.getByTestId("search-prompt-state")).toBeInTheDocument();
  });

  it("shows empty state when no results match", async () => {
    setLocation("/search?q=nomatchxyz");
    signInAs("RECRUIT");
    renderWithProviders(<SearchPageView />);

    expect(await screen.findByTestId("search-empty")).toHaveTextContent("No matching results");
  });

  it("omits zero-hit groups and shows empty state when backend returns only empty groups", async () => {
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

    setLocation("/search?q=zero");
    signInAs("RECRUIT");
    renderWithProviders(<SearchPageView />);

    expect(await screen.findByTestId("search-empty")).toHaveTextContent("No matching results");
    expect(screen.queryByTestId("search-group-TASK")).not.toBeInTheDocument();
  });

  it("shows error state and retries on click", async () => {
    const user = userEvent.setup();
    let fail = true;
    server.use(
      http.get("*/api/v1/search", () => {
        if (fail) {
          return HttpResponse.json({ title: "Server Error", status: 500, detail: "Backend down." }, { status: 500 });
        }
        return HttpResponse.json({ query: "VPN", from: null, to: null, totalMatches: 0, groups: [] });
      }),
    );

    setLocation("/search?q=VPN");
    signInAs("RECRUIT");
    renderWithProviders(<SearchPageView />);

    expect(await screen.findByTestId("search-error")).toHaveTextContent("Backend down.");

    fail = false;
    await user.click(screen.getByTestId("search-retry"));
    expect(await screen.findByTestId("search-empty")).toBeInTheDocument();
  });

  it("respects role scoping so managers never see private recruit notes", async () => {
    setLocation("/search?q=Flyway");
    signInAs("MANAGER");
    renderWithProviders(<SearchPageView />);

    // Issue 103 mentions Flyway and is visible to manager; Note 2 is Riley's private note and must not appear.
    expect(await screen.findByTestId("search-group-ISSUE")).toBeInTheDocument();
    expect(screen.queryByTestId("search-group-NOTE")).not.toBeInTheDocument();
  });
});
