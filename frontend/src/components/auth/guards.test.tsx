import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { useAuth } from "@/features/auth/AuthContext";
import { renderWithProviders, signInAs } from "@/test/render";
import { routerMock, setLocation } from "@/test/navigation";
import { RequireAuth, RequireRole } from "./index";

describe("RequireAuth", () => {
  it("redirects anonymous users to login with a return path", async () => {
    setLocation("/tasks?status=OPEN");
    renderWithProviders(
      <RequireAuth>
        <p>secret</p>
      </RequireAuth>,
    );
    expect(screen.getByTestId("auth-loading")).toBeInTheDocument();
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/login?next=%2Ftasks%3Fstatus%3DOPEN"));
    expect(screen.queryByText("secret")).not.toBeInTheDocument();
  });

  it("renders children for signed-in users", async () => {
    signInAs("RECRUIT");
    renderWithProviders(
      <RequireAuth>
        <p>secret</p>
      </RequireAuth>,
    );
    expect(await screen.findByText("secret")).toBeInTheDocument();
    expect(routerMock.replace).not.toHaveBeenCalled();
  });
});

function SignOutButton() {
  const { logout } = useAuth();
  return <button onClick={() => logout()}>sign out</button>;
}

describe("RequireAuth after sign-out", () => {
  it("goes to the plain login page without a return path", async () => {
    setLocation("/dashboard");
    signInAs("RECRUIT");
    renderWithProviders(
      <>
        <SignOutButton />
        <RequireAuth>
          <p>secret</p>
        </RequireAuth>
      </>,
    );
    await screen.findByText("secret");
    await userEvent.setup().click(screen.getByRole("button", { name: "sign out" }));
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/login"));
    expect(routerMock.replace).not.toHaveBeenCalledWith(expect.stringContaining("next="));
  });
});

describe("RequireRole", () => {
  it("TC-SEC-005 shows access denied to other roles", async () => {
    signInAs("RECRUIT");
    renderWithProviders(
      <RequireRole roles={["MANAGER", "ADMIN"]}>
        <p>reports</p>
      </RequireRole>,
    );
    expect(await screen.findByTestId("access-denied")).toHaveTextContent("manager and admin accounts");
    expect(screen.queryByText("reports")).not.toBeInTheDocument();
  });

  it("renders children for allowed roles", async () => {
    signInAs("MANAGER");
    renderWithProviders(
      <RequireRole roles={["MANAGER", "ADMIN"]}>
        <p>reports</p>
      </RequireRole>,
    );
    expect(await screen.findByText("reports")).toBeInTheDocument();
  });
});
