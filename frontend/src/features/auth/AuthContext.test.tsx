import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { MOCK_PASSWORD } from "@/mocks/handlers/auth";
import { session } from "@/lib/auth/session";
import { renderWithProviders, signInAs } from "@/test/render";
import { useAuth } from "./AuthContext";

function Probe() {
  const { status, user, login, logout, hasRole } = useAuth();
  return (
    <div>
      <p data-testid="status">{status}</p>
      <p data-testid="user">{user?.email ?? "none"}</p>
      <p data-testid="is-manager">{String(hasRole("MANAGER", "ADMIN"))}</p>
      <button onClick={() => login({ email: "manager@onboarding.local", password: MOCK_PASSWORD })}>login</button>
      <button onClick={() => logout()}>logout</button>
    </div>
  );
}

describe("AuthProvider", () => {
  it("is unauthenticated without stored tokens", async () => {
    renderWithProviders(<Probe />);
    expect(screen.getByTestId("status")).toHaveTextContent("loading");
    expect(await screen.findByText("unauthenticated")).toBeInTheDocument();
  });

  it("restores the session from stored tokens", async () => {
    signInAs("RECRUIT");
    renderWithProviders(<Probe />);
    expect(await screen.findByText("recruit@onboarding.local")).toBeInTheDocument();
    expect(screen.getByTestId("status")).toHaveTextContent("authenticated");
    expect(screen.getByTestId("is-manager")).toHaveTextContent("false");
  });

  it("logs in and out", async () => {
    const user = userEvent.setup();
    renderWithProviders(<Probe />);
    await screen.findByText("unauthenticated");

    await user.click(screen.getByRole("button", { name: "login" }));
    expect(await screen.findByText("manager@onboarding.local")).toBeInTheDocument();
    expect(screen.getByTestId("is-manager")).toHaveTextContent("true");
    expect(session.getAccessToken()).toBe("mock-access-2");

    await user.click(screen.getByRole("button", { name: "logout" }));
    expect(await screen.findByText("unauthenticated")).toBeInTheDocument();
    expect(session.hasTokens()).toBe(false);
  });

  it("signs out when the session expires", async () => {
    signInAs("ADMIN");
    renderWithProviders(<Probe />);
    await screen.findByText("admin@onboarding.local");
    session.expire();
    await waitFor(() => expect(screen.getByTestId("status")).toHaveTextContent("unauthenticated"));
  });

  it("useAuth requires the provider", () => {
    expect(() => render(<Probe />)).toThrow("useAuth must be used inside <AuthProvider>");
  });
});
