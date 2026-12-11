import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { MOCK_PASSWORD } from "@/mocks/handlers/auth";
import { server } from "@/mocks/server";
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

  it("revokes a refresh token rotated during logout", async () => {
    const user = userEvent.setup();
    renderWithProviders(<Probe />);
    await screen.findByText("unauthenticated");
    await user.click(screen.getByRole("button", { name: "login" }));
    await screen.findByText("manager@onboarding.local");
    const original = session.getRefreshToken();
    session.save({ accessToken: "expired", refreshToken: original! });
    const revoked: (string | undefined)[] = [];
    server.events.on("request:start", async ({ request }) => {
      if (request.url.endsWith("/api/v1/auth/logout")) {
        const text = await request.clone().text();
        revoked.push(text ? (JSON.parse(text) as { refreshToken?: string }).refreshToken : undefined);
      }
    });

    await user.click(screen.getByRole("button", { name: "logout" }));
    await screen.findByText("unauthenticated");
    server.events.removeAllListeners();

    // 401 → refresh → retry with the original token, then the rotated token is revoked as well.
    expect(revoked).toHaveLength(3);
    expect(revoked.slice(0, 2)).toEqual([original, original]);
    expect(revoked[2]).toMatch(/^mock-refresh-/);
    expect(revoked[2]).not.toBe(original);
  });

  it("follows an account switch made in another tab", async () => {
    signInAs("RECRUIT");
    renderWithProviders(<Probe />);
    await screen.findByText("recruit@onboarding.local");

    signInAs("MANAGER");
    act(() => {
      window.dispatchEvent(new StorageEvent("storage", { key: "diary.refreshToken" }));
    });
    expect(await screen.findByText("manager@onboarding.local")).toBeInTheDocument();

    session.clear();
    act(() => {
      window.dispatchEvent(new StorageEvent("storage", { key: "diary.refreshToken" }));
    });
    await waitFor(() => expect(screen.getByTestId("status")).toHaveTextContent("unauthenticated"));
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
