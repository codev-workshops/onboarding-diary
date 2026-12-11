import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { server } from "@/mocks/server";
import { renderWithProviders, signInAs } from "@/test/render";
import { DashboardView } from "./DashboardView";

describe("DashboardView", () => {
  it("greets the user and shows API status UP", async () => {
    signInAs("RECRUIT");
    renderWithProviders(<DashboardView />);
    expect(await screen.findByRole("heading", { level: 1, name: "Welcome, Riley Recruit" })).toBeInTheDocument();
    expect(await screen.findByText("UP")).toBeInTheDocument();
    expect(screen.getByTestId("dashboard-empty")).toBeInTheDocument();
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
