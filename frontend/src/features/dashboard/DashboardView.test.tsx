import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { problem } from "@/mocks/handlers/problem";
import { server } from "@/mocks/server";
import { renderWithProviders, signInAs } from "@/test/render";
import { DashboardView } from "./DashboardView";

describe("DashboardView", () => {
  it("renders recruit stat cards, greeting, and API status UP without recruit table", async () => {
    signInAs("RECRUIT");
    renderWithProviders(<DashboardView />);

    expect(await screen.findByRole("heading", { level: 1, name: "Welcome, Riley Recruit" })).toBeInTheDocument();
    expect(await screen.findByText("UP")).toBeInTheDocument();

    expect(await screen.findByTestId("stat-tasks-done-value")).toHaveTextContent("6");
    expect(screen.getByTestId("stat-tasks-in-progress-value")).toHaveTextContent("3");
    expect(screen.getByTestId("stat-tasks-overdue-value")).toHaveTextContent("1");
    expect(screen.getByTestId("stat-open-issues-value")).toHaveTextContent("2");
    expect(screen.getByTestId("stat-feedback-value")).toHaveTextContent("3");
    expect(screen.getByTestId("stat-notes-value")).toHaveTextContent("5");

    expect(screen.queryByTestId("dashboard-recruits-section")).not.toBeInTheDocument();
    expect(screen.queryByTestId("dashboard-view-reports")).not.toBeInTheDocument();
  });

  it("renders manager stat cards and team per-recruit progress table", async () => {
    signInAs("MANAGER");
    renderWithProviders(<DashboardView />);

    expect(await screen.findByRole("heading", { level: 1, name: "Welcome, Morgan Manager" })).toBeInTheDocument();
    expect(screen.getByTestId("dashboard-view-reports")).toHaveAttribute("href", "/reports");

    expect(await screen.findByTestId("stat-recruits-value")).toHaveTextContent("2");
    expect(screen.getByTestId("stat-tasks-done-value")).toHaveTextContent("14");
    expect(screen.getByTestId("stat-tasks-overdue-value")).toHaveTextContent("2");
    expect(screen.getByTestId("stat-open-issues-value")).toHaveTextContent("3");

    const table = await screen.findByTestId("dashboard-recruits-table");
    expect(within(table).getByTestId("recruit-row-3")).toBeInTheDocument();
    expect(within(table).getByTestId("recruit-row-4")).toBeInTheDocument();
    expect(within(table).queryByTestId("recruit-row-5")).not.toBeInTheDocument();
    expect(within(table).getByTestId("recruit-completion-3")).toHaveTextContent("50%");
    expect(within(table).getByTestId("recruit-tasks-3")).toHaveTextContent("6 / 12");
    expect(within(table).getByTestId("recruit-overdue-3")).toHaveTextContent("1");
    expect(within(table).getByTestId("recruit-issues-3")).toHaveTextContent("2");
  });

  it("renders admin org-wide stat cards and all recruits", async () => {
    signInAs("ADMIN");
    renderWithProviders(<DashboardView />);

    expect(await screen.findByRole("heading", { level: 1, name: "Welcome, Ada Admin" })).toBeInTheDocument();
    expect(await screen.findByTestId("stat-total-users-value")).toHaveTextContent("6");
    expect(screen.getByTestId("stat-tasks-done-value")).toHaveTextContent("21");
    expect(screen.getByTestId("stat-tasks-overdue-value")).toHaveTextContent("3");
    expect(screen.getByTestId("stat-open-issues-value")).toHaveTextContent("4");

    const table = await screen.findByTestId("dashboard-recruits-table");
    expect(within(table).getByTestId("recruit-row-3")).toBeInTheDocument();
    expect(within(table).getByTestId("recruit-row-4")).toBeInTheDocument();
    expect(within(table).getByTestId("recruit-row-5")).toBeInTheDocument();
  });

  it("renders cleanly with retry when dashboard endpoints return 404", async () => {
    server.use(
      http.get("*/api/v1/dashboard/summary", () => problem(404, "Endpoint not found.")),
      http.get("*/api/v1/dashboard/recruits", () => problem(404, "Endpoint not found.")),
    );
    signInAs("MANAGER");
    renderWithProviders(<DashboardView />);

    expect(await screen.findByRole("heading", { level: 1, name: "Welcome, Morgan Manager" })).toBeInTheDocument();
    expect(await screen.findByText("UP")).toBeInTheDocument();
    expect(await screen.findByTestId("dashboard-summary-error")).toBeInTheDocument();
    expect(await screen.findByTestId("dashboard-recruits-error")).toBeInTheDocument();

    server.resetHandlers();
    const user = userEvent.setup();
    await user.click(screen.getByTestId("dashboard-summary-retry"));
    await user.click(screen.getByTestId("dashboard-recruits-retry"));

    expect(await screen.findByTestId("stat-recruits-value")).toHaveTextContent("2");
    expect(await screen.findByTestId("dashboard-recruits-table")).toBeInTheDocument();
  });

  it("renders empty state when manager has no recruits", async () => {
    server.use(http.get("*/api/v1/dashboard/recruits", () => HttpResponse.json({ items: [] })));
    signInAs("MANAGER");
    renderWithProviders(<DashboardView />);

    expect(await screen.findByTestId("dashboard-recruits-empty")).toBeInTheDocument();
  });

  it("TC-UI-001 shows an error with retry when the API is down", async () => {
    server.use(http.get("*/api/health", () => new HttpResponse(null, { status: 503 })));
    signInAs("MANAGER");
    renderWithProviders(<DashboardView />);
    expect(await screen.findByText("Unavailable")).toBeInTheDocument();

    server.resetHandlers();
    await userEvent.setup().click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByText("UP")).toBeInTheDocument();
  });
});
