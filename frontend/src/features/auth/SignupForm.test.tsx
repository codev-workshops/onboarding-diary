import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http } from "msw";
import { describe, expect, it } from "vitest";
import { problem } from "@/mocks/handlers/problem";
import { server } from "@/mocks/server";
import { renderWithProviders } from "@/test/render";
import { routerMock } from "@/test/navigation";
import { SignupForm } from "./SignupForm";

async function fill(email: string, password = "Secret12345", confirm = password) {
  const user = userEvent.setup();
  await user.type(screen.getByTestId("signup-full-name"), "Sam Recruit");
  await user.type(screen.getByTestId("signup-email"), email);
  await user.type(screen.getByTestId("signup-password"), password);
  await user.type(screen.getByTestId("signup-confirm-password"), confirm);
  await user.click(screen.getByTestId("signup-submit"));
}

describe("SignupForm", () => {
  it("enforces the password policy and matching confirmation", async () => {
    renderWithProviders(<SignupForm />);
    await fill("sam@example.com", "onlyletterslong", "different");
    expect(await screen.findByTestId("signup-password-error")).toHaveTextContent("Password must contain a digit");
    expect(screen.getByTestId("signup-confirm-password-error")).toHaveTextContent("Passwords do not match");
  });

  it("rejects passwords beyond the 72-byte limit", async () => {
    renderWithProviders(<SignupForm />);
    await fill("sam@example.com", `${"é".repeat(36)}a1`);
    expect(await screen.findByTestId("signup-password-error")).toHaveTextContent("Password is too long");
  });

  it("creates the account and opens the dashboard", async () => {
    renderWithProviders(<SignupForm />);
    await fill("sam@example.com");
    await waitFor(() => expect(routerMock.replace).toHaveBeenCalledWith("/dashboard"));
  });

  it("shows a duplicate email under the email field", async () => {
    renderWithProviders(<SignupForm />);
    await fill("recruit@onboarding.local");
    expect(await screen.findByTestId("signup-email-error")).toHaveTextContent("already exists");
  });

  it("maps server field errors and falls back to a form error", async () => {
    server.use(
      http.post("*/api/v1/auth/signup", () =>
        problem(400, "Validation failed", [{ field: "fullName", message: "Full name is too long" }]),
      ),
    );
    renderWithProviders(<SignupForm />);
    await fill("a@example.com");
    expect(await screen.findByTestId("signup-full-name-error")).toHaveTextContent("Full name is too long");

    server.use(http.post("*/api/v1/auth/signup", () => problem(400, "Bad request")));
    await userEvent.setup().click(screen.getByTestId("signup-submit"));
    expect(await screen.findByTestId("signup-error")).toHaveTextContent("Bad request");
  });
});
