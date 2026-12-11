import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http } from "msw";
import { describe, expect, it, vi } from "vitest";
import { RequireRole } from "@/components/auth";
import { problem } from "@/mocks/handlers/problem";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import { ReportsView } from "./ReportsView";

describe("ReportsView", () => {
  it("blocks recruits when wrapped in RequireRole", async () => {
    signInAs("RECRUIT");
    renderWithProviders(
      <RequireRole roles={["MANAGER", "ADMIN"]}>
        <ReportsView />
      </RequireRole>,
    );

    expect(await screen.findByTestId("access-denied")).toBeInTheDocument();
    expect(screen.queryByTestId("reports-page")).not.toBeInTheDocument();
  });

  it("renders all 4 report tabs for manager", async () => {
    setLocation("/reports");
    signInAs("MANAGER");
    renderWithProviders(<ReportsView />);
    const user = userEvent.setup();

    expect(await screen.findByTestId("reports-page")).toBeInTheDocument();
    const recruitTable = await screen.findByTestId("report-table-recruit-progress");
    expect(within(recruitTable).getByTestId("report-recruit-row-3")).toBeInTheDocument();
    expect(within(recruitTable).getByTestId("report-recruit-row-4")).toBeInTheDocument();
    expect(within(recruitTable).queryByTestId("report-recruit-row-5")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("reports-tabs-tasks"));
    const tasksTable = await screen.findByTestId("report-table-tasks");
    expect(within(tasksTable).getByTestId("report-task-row-ORIENTATION")).toBeInTheDocument();
    expect(within(tasksTable).getByTestId("report-task-row-ACCESS_SETUP")).toBeInTheDocument();
    expect(routerMock.replace).toHaveBeenCalledWith("/reports?tab=tasks");

    await user.click(screen.getByTestId("reports-tabs-issues"));
    const issuesTable = await screen.findByTestId("report-table-issues");
    expect(within(issuesTable).getByTestId("report-issue-row-0-2 days")).toBeInTheDocument();
    expect(within(issuesTable).getByTestId("report-issue-row-3-7 days")).toBeInTheDocument();
    expect(within(issuesTable).getByTestId("report-issue-row->7 days")).toBeInTheDocument();

    await user.click(screen.getByTestId("reports-tabs-feedback"));
    const feedbackTable = await screen.findByTestId("report-table-feedback");
    expect(within(feedbackTable).getByTestId("report-feedback-row-3")).toHaveTextContent("4.3 / 5");
    expect(within(feedbackTable).getByTestId("report-feedback-row-4")).toHaveTextContent("4.5 / 5");
  });

  it("shows org-wide recruits and null rating fallback for admin", async () => {
    setLocation("/reports?tab=feedback");
    signInAs("ADMIN");
    renderWithProviders(<ReportsView />);

    const feedbackTable = await screen.findByTestId("report-table-feedback");
    expect(within(feedbackTable).getByTestId("report-feedback-row-5")).toHaveTextContent("No ratings");
  });

  it("filters by recruit and date range, updates URL, and resets empty state", async () => {
    setLocation("/reports");
    signInAs("MANAGER");
    renderWithProviders(<ReportsView />);
    const user = userEvent.setup();

    await screen.findByTestId("report-table-recruit-progress");
    const recruitSelect = screen.getByTestId("report-filter-recruit");
    await screen.findByRole("option", { name: "Riley Recruit" });

    await user.selectOptions(recruitSelect, "3");
    const table = await screen.findByTestId("report-table-recruit-progress");
    expect(within(table).getByTestId("report-recruit-row-3")).toBeInTheDocument();
    expect(within(table).queryByTestId("report-recruit-row-4")).not.toBeInTheDocument();
    expect(routerMock.replace).toHaveBeenCalledWith("/reports?recruitId=3");

    const fromInput = screen.getByTestId("report-filter-from");
    await user.clear(fromInput);
    await user.type(fromInput, "2095-01-01");
    expect(await screen.findByTestId("report-empty")).toBeInTheDocument();

    await user.click(screen.getByTestId("report-empty-reset"));
    expect(await screen.findByTestId("report-recruit-row-4")).toBeInTheDocument();
  });

  it("exports active report as CSV with Accept: text/csv", async () => {
    setLocation("/reports?tab=tasks");
    signInAs("MANAGER");

    let capturedAccept: string | null = null;
    let capturedUrl = "";
    server.use(
      http.get("*/api/v1/reports/tasks", ({ request }) => {
        capturedAccept = request.headers.get("Accept");
        capturedUrl = request.url;
        if (capturedAccept?.includes("text/csv")) {
          return new Response("category,todo,inProgress,blocked,done,total\nORIENTATION,1,1,0,5,7", {
            status: 200,
            headers: {
              "Content-Type": "text/csv; charset=utf-8",
              "Content-Disposition": 'attachment; filename="tasks-report.csv"',
            },
          });
        }
        return Response.json({
          items: [{ category: "ORIENTATION", todo: 1, inProgress: 1, blocked: 0, done: 5, total: 7 }],
        });
      }),
    );

    const createObjectURL = vi.spyOn(URL, "createObjectURL").mockReturnValue("blob:mock-csv");
    const revokeObjectURL = vi.spyOn(URL, "revokeObjectURL").mockImplementation(() => {});
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    try {
      renderWithProviders(<ReportsView />);
      await screen.findByTestId("report-table-tasks");

      await userEvent.setup().click(screen.getByTestId("report-export-csv"));

      expect(await screen.findByTestId("report-export-status")).toHaveTextContent("Exported tasks-report.csv");
      expect(capturedAccept).toContain("text/csv");
      expect(capturedUrl).toContain("/api/v1/reports/tasks");
      expect(createObjectURL).toHaveBeenCalledTimes(1);
      expect(clickSpy).toHaveBeenCalledTimes(1);
      expect(revokeObjectURL).toHaveBeenCalledWith("blob:mock-csv");
    } finally {
      createObjectURL.mockRestore();
      revokeObjectURL.mockRestore();
      clickSpy.mockRestore();
    }
  });

  it("shows error alerts and retry when report or export fails with 404", async () => {
    setLocation("/reports");
    server.use(http.get("*/api/v1/reports/recruit-progress", () => problem(404, "Reports API not ready.")));
    signInAs("MANAGER");
    renderWithProviders(<ReportsView />);
    const user = userEvent.setup();

    expect(await screen.findByTestId("report-error")).toHaveTextContent("Reports API not ready.");

    await user.click(screen.getByTestId("report-export-csv"));
    expect(await screen.findByTestId("report-export-error")).toHaveTextContent("Reports API not ready.");

    server.resetHandlers();
    await user.click(screen.getByTestId("report-retry"));
    expect(await screen.findByTestId("report-table-recruit-progress")).toBeInTheDocument();
  });

  it("resets filters and tab when URL query params are cleared by navigation", async () => {
    setLocation("/reports?tab=issues&from=2026-02-01&recruitId=3");
    signInAs("MANAGER");
    const { rerender } = renderWithProviders(<ReportsView />);

    expect(await screen.findByTestId("report-table-issues")).toBeInTheDocument();
    await screen.findByRole("option", { name: "Riley Recruit" });
    expect(screen.getByTestId("report-filter-from")).toHaveValue("2026-02-01");
    expect(screen.getByTestId("report-filter-recruit")).toHaveValue("3");

    setLocation("/reports");
    rerender(<ReportsView />);

    expect(await screen.findByTestId("report-table-recruit-progress")).toBeInTheDocument();
    expect(screen.getByTestId("report-filter-from")).toHaveValue("");
    expect(screen.getByTestId("report-filter-recruit")).toHaveValue("");
  });
});
