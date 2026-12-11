import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { MOCK_PASSWORD } from "@/mocks/handlers/auth";
import { server } from "@/mocks/server";
import { renderWithProviders, signInAs } from "@/test/render";
import { ProfileView } from "./ProfileView";

describe("ProfileView", () => {
  it("shows the profile and saves a new name", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    renderWithProviders(<ProfileView />);
    const details = await screen.findByTestId("profile-details");
    expect(within(details).getByTestId("profile-email")).toHaveTextContent("recruit@onboarding.local");
    expect(within(details).getByTestId("profile-manager")).toHaveTextContent("Morgan Manager");
    expect(within(details).getByTestId("profile-role")).toHaveTextContent("Recruit");

    const name = screen.getByTestId("profile-full-name-input");
    await user.clear(name);
    await user.click(screen.getByTestId("profile-save"));
    expect(await screen.findByTestId("profile-full-name-input-error")).toHaveTextContent("Full name is required");

    await user.type(name, "Riley R.");
    await user.click(screen.getByTestId("profile-save"));
    expect(await screen.findByTestId("profile-message")).toHaveTextContent("Profile saved.");
    expect(screen.getByTestId("profile-full-name")).toHaveTextContent("Riley R.");
  });

  it("shows a save error", async () => {
    server.use(http.put("*/api/v1/auth/me", () => HttpResponse.error()));
    signInAs("ADMIN");
    renderWithProviders(<ProfileView />);
    await userEvent.setup().click(await screen.findByTestId("profile-save"));
    expect(await screen.findByTestId("profile-message")).toHaveTextContent("Something went wrong");
  });

  it("changes the password and reports a wrong current password", async () => {
    const user = userEvent.setup();
    signInAs("MANAGER");
    renderWithProviders(<ProfileView />);
    await screen.findByTestId("password-form");

    await user.type(screen.getByTestId("password-current"), "wrong-password");
    await user.type(screen.getByTestId("password-new"), "NewSecret123");
    await user.type(screen.getByTestId("password-confirm"), "NewSecret123");
    await user.click(screen.getByTestId("password-save"));
    expect(await screen.findByTestId("password-current-error")).toHaveTextContent("Current password is incorrect.");

    await user.clear(screen.getByTestId("password-current"));
    await user.type(screen.getByTestId("password-current"), MOCK_PASSWORD);
    await user.click(screen.getByTestId("password-save"));
    expect(await screen.findByTestId("password-message")).toHaveTextContent("Password changed.");
    expect(screen.getByTestId("password-current")).toHaveValue("");
  });

  it("shows a generic password error", async () => {
    server.use(http.post("*/api/v1/auth/password/change", () => HttpResponse.error()));
    const user = userEvent.setup();
    signInAs("MANAGER");
    renderWithProviders(<ProfileView />);
    await user.type(await screen.findByTestId("password-current"), MOCK_PASSWORD);
    await user.type(screen.getByTestId("password-new"), "NewSecret123");
    await user.type(screen.getByTestId("password-confirm"), "NewSecret123");
    await user.click(screen.getByTestId("password-save"));
    expect(await screen.findByTestId("password-message")).toHaveTextContent("Something went wrong");
  });
});
