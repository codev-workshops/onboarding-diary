import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { MOCK_RESET_TOKEN } from "@/mocks/handlers/auth";
import { server } from "@/mocks/server";
import { renderWithProviders } from "@/test/render";
import { setLocation } from "@/test/navigation";
import { ForgotPasswordForm } from "./ForgotPasswordForm";
import { ResetPasswordForm } from "./ResetPasswordForm";

describe("ForgotPasswordForm", () => {
  it("always confirms that a link was sent", async () => {
    const user = userEvent.setup();
    renderWithProviders(<ForgotPasswordForm />);
    await user.type(screen.getByTestId("forgot-email"), "nobody@example.com");
    await user.click(screen.getByTestId("forgot-submit"));
    expect(await screen.findByTestId("forgot-success")).toHaveTextContent("Check your inbox");

    await user.click(screen.getByTestId("forgot-send-another"));
    expect(screen.getByTestId("forgot-email")).toHaveValue("nobody@example.com");
    expect(screen.getByTestId("forgot-submit")).toBeInTheDocument();
  });

  it("shows a fresh form when the page is shown again", async () => {
    const user = userEvent.setup();
    const { unmount } = renderWithProviders(<ForgotPasswordForm />);
    await user.type(screen.getByTestId("forgot-email"), "nobody@example.com");
    await user.click(screen.getByTestId("forgot-submit"));
    await screen.findByTestId("forgot-success");
    unmount();
    renderWithProviders(<ForgotPasswordForm />);
    expect(screen.getByTestId("forgot-email")).toHaveValue("");
  });

  it("shows an error when the request fails", async () => {
    server.use(http.post("*/api/v1/auth/password/forgot", () => HttpResponse.error()));
    const user = userEvent.setup();
    renderWithProviders(<ForgotPasswordForm />);
    await user.type(screen.getByTestId("forgot-email"), "a@example.com");
    await user.click(screen.getByTestId("forgot-submit"));
    expect(await screen.findByTestId("forgot-error")).toHaveTextContent("Something went wrong");
  });
});

describe("ResetPasswordForm", () => {
  async function submit(password = "NewSecret123", confirm = password) {
    const user = userEvent.setup();
    await user.type(screen.getByTestId("reset-new-password"), password);
    await user.type(screen.getByTestId("reset-confirm-password"), confirm);
    await user.click(screen.getByTestId("reset-submit"));
  }

  it("explains a link without a token", () => {
    renderWithProviders(<ResetPasswordForm />);
    expect(screen.getByTestId("reset-missing-token")).toBeInTheDocument();
    expect(screen.getByTestId("reset-request-new-link")).toHaveAttribute("href", "/forgot-password");
  });

  it("resets the password with a valid token", async () => {
    setLocation(`/reset-password?token=${MOCK_RESET_TOKEN}`);
    renderWithProviders(<ResetPasswordForm />);
    await submit();
    expect(await screen.findByTestId("reset-success")).toBeInTheDocument();
    expect(screen.getByTestId("reset-login-link")).toHaveAttribute("href", "/login");
  });

  it("rejects an invalid token and mismatched passwords", async () => {
    setLocation("/reset-password?token=used");
    renderWithProviders(<ResetPasswordForm />);
    await submit("NewSecret123", "Other123456");
    expect(await screen.findByTestId("reset-confirm-password-error")).toHaveTextContent("Passwords do not match");

    const user = userEvent.setup();
    await user.clear(screen.getByTestId("reset-confirm-password"));
    await user.type(screen.getByTestId("reset-confirm-password"), "NewSecret123");
    await user.click(screen.getByTestId("reset-submit"));
    expect(await screen.findByTestId("reset-error")).toHaveTextContent("Reset token is invalid or has expired.");
  });
});
