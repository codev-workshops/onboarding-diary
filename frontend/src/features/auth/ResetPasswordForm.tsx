"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { Alert, Button, Input, buttonClasses } from "@/components/ui";
import { apiClient } from "@/lib/api/client";
import { errorMessage, unwrap } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import { AuthCard, linkClasses } from "./AuthCard";
import { PASSWORD_HINT, resetPasswordSchema } from "./schemas";

export function ResetPasswordForm() {
  const token = useSearchParams().get("token");
  const [done, setDone] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useZodForm(resetPasswordSchema, { defaultValues: { newPassword: "", confirmPassword: "" } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async ({ newPassword }) => {
    if (!token) return;
    setFormError(null);
    try {
      await unwrap(apiClient.POST("/api/v1/auth/password/reset", { body: { token, newPassword } }));
      setDone(true);
    } catch (error) {
      setFormError(errorMessage(error));
    }
  });

  const requestNewLink = (
    <Link href="/forgot-password" className={linkClasses} data-testid="reset-request-new-link">
      Request a new link
    </Link>
  );

  return (
    <AuthCard title="Choose a new password" data-testid="reset-password-page">
      {!token ? (
        <Alert tone="danger" title="This reset link is incomplete" data-testid="reset-missing-token">
          Open the link from your email again, or {requestNewLink}.
        </Alert>
      ) : done ? (
        <div className="flex flex-col gap-4">
          <Alert tone="success" title="Password updated" data-testid="reset-success">
            You can now sign in with your new password.
          </Alert>
          <Link href="/login" className={buttonClasses()} data-testid="reset-login-link">
            Go to sign in
          </Link>
        </div>
      ) : (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="reset-form">
          {formError ? (
            <Alert tone="danger" data-testid="reset-error">
              {formError} {requestNewLink}
            </Alert>
          ) : null}
          <Input
            label="New password"
            type="password"
            autoComplete="new-password"
            hint={PASSWORD_HINT}
            error={errors.newPassword?.message}
            data-testid="reset-new-password"
            {...form.register("newPassword")}
          />
          <Input
            label="Confirm new password"
            type="password"
            autoComplete="new-password"
            error={errors.confirmPassword?.message}
            data-testid="reset-confirm-password"
            {...form.register("confirmPassword")}
          />
          <Button type="submit" loading={isSubmitting} data-testid="reset-submit">
            Update password
          </Button>
        </form>
      )}
    </AuthCard>
  );
}
