import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { session } from "@/lib/auth/session";
import { renderWithProviders, signInAs } from "@/test/render";
import { routerMock, setLocation } from "@/test/navigation";
import { AppShell } from "./AppShell";

describe("AppShell", () => {
  it("shows no navigation when signed out", async () => {
    renderWithProviders(<AppShell>content</AppShell>);
    expect(screen.getByTestId("app-title")).toHaveTextContent("Onboarding Diary");
    await waitFor(() => expect(screen.queryByTestId("app-nav")).not.toBeInTheDocument());
    expect(screen.getByTestId("app-main")).toHaveTextContent("content");
  });

  it("hides manager/admin links from recruits and marks the current page", async () => {
    setLocation("/tasks/42");
    signInAs("RECRUIT");
    renderWithProviders(<AppShell>content</AppShell>);
    expect(await screen.findByTestId("nav-user")).toHaveTextContent("Riley Recruit");
    for (const id of ["nav-dashboard", "nav-tasks", "nav-issues", "nav-feedback", "nav-notes", "nav-profile"]) {
      expect(screen.getByTestId(id)).toBeInTheDocument();
    }
    expect(screen.queryByTestId("nav-reports")).not.toBeInTheDocument();
    expect(screen.queryByTestId("nav-users")).not.toBeInTheDocument();
    expect(screen.getByTestId("nav-tasks")).toHaveAttribute("aria-current", "page");
    expect(screen.getByTestId("nav-dashboard")).not.toHaveAttribute("aria-current");
  });

  it.each(["MANAGER", "ADMIN"] as const)("shows reports and users to %s", async (role) => {
    signInAs(role);
    renderWithProviders(<AppShell>content</AppShell>);
    expect(await screen.findByTestId("nav-reports")).toHaveAttribute("href", "/reports");
    expect(screen.getByTestId("nav-users")).toHaveAttribute("href", "/users");
    expect(screen.getByTestId("nav-user-role")).toHaveTextContent(role);
  });

  it("toggles the mobile menu and signs out", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    renderWithProviders(<AppShell>content</AppShell>);
    const toggle = await screen.findByTestId("nav-menu-toggle");
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    await user.click(toggle);
    expect(toggle).toHaveAttribute("aria-expanded", "true");

    await user.click(screen.getByTestId("nav-sign-out"));
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/login"));
    expect(session.hasTokens()).toBe(false);
    expect(screen.queryByTestId("app-nav")).not.toBeInTheDocument();
  });
});
