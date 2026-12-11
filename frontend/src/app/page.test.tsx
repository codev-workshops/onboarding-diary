import { screen } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { server } from "@/mocks/server";
import { renderWithProviders } from "@/test/render";
import HomePage from "./page";

describe("HomePage", () => {
  it("renders the shell heading and the mocked API status", async () => {
    renderWithProviders(<HomePage />);

    expect(screen.getByRole("heading", { level: 1, name: /welcome to onboarding diary/i })).toBeInTheDocument();
    expect(await screen.findByText("UP")).toBeInTheDocument();
  });

  it("shows an error state with retry when the API fails", async () => {
    server.use(http.get("*/api/health", () => HttpResponse.json({ status: 503 }, { status: 503 })));

    renderWithProviders(<HomePage />);

    expect(await screen.findByText("Unavailable")).toBeInTheDocument();
    expect(screen.getByTestId("api-status-retry")).toBeInTheDocument();
  });
});
