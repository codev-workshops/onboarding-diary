import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { MOCK_PASSWORD } from "@/mocks/handlers/auth";
import { renderWithProviders, signInAs } from "@/test/render";
import { routerMock, setLocation } from "@/test/navigation";
import { LoginForm } from "./LoginForm";

describe("LoginForm", () => {
  it("TC-AUTH-009 shows validation errors under the fields", async () => {
    const user = userEvent.setup();
    renderWithProviders(<LoginForm />);
    await user.click(screen.getByTestId("login-submit"));
    expect(await screen.findByTestId("login-email-error")).toHaveTextContent("Email is required");
    expect(screen.getByTestId("login-password-error")).toHaveTextContent("Password is required");
    expect(screen.getByTestId("login-email")).toHaveAttribute("aria-invalid", "true");

    await user.type(screen.getByTestId("login-email"), "not-an-email");
    await user.click(screen.getByTestId("login-submit"));
    expect(await screen.findByText("Enter a valid email address")).toBeInTheDocument();
  });

  it("shows the server error for wrong credentials", async () => {
    const user = userEvent.setup();
    renderWithProviders(<LoginForm />);
    await user.type(screen.getByLabelText("Email"), "recruit@onboarding.local");
    await user.type(screen.getByLabelText("Password"), "wrong-password");
    await user.click(screen.getByTestId("login-submit"));
    expect(await screen.findByTestId("login-error")).toHaveTextContent("Invalid email or password.");
    expect(routerMock.replace).not.toHaveBeenCalled();
  });

  it("TC-AUTH-009 signs in and returns to the requested page", async () => {
    const user = userEvent.setup();
    setLocation("/login?next=%2Ftasks");
    renderWithProviders(<LoginForm />);
    await user.type(screen.getByLabelText("Email"), "Recruit@Onboarding.local");
    await user.type(screen.getByLabelText("Password"), MOCK_PASSWORD);
    await user.click(screen.getByTestId("login-submit"));
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/tasks"));
  });

  it("ignores unsafe next targets and redirects signed-in users", async () => {
    setLocation("/login?next=%2F%2Fevil.example");
    signInAs("ADMIN");
    renderWithProviders(<LoginForm />);
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/dashboard"));
  });
});
