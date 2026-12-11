"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Alert, Button, Input } from "@/components/ui";
import { apiClient } from "@/lib/api/client";
import { errorMessage, unwrap } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import { AuthCard, linkClasses } from "./AuthCard";
import { forgotPasswordSchema } from "./schemas";

export function ForgotPasswordForm() {
  const [sent, setSent] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useZodForm(forgotPasswordSchema, { defaultValues: { email: "" } });
  const { errors, isSubmitting } = form.formState;
  const { reset } = form;

  // Next.js keeps visited pages mounted but hidden; start fresh whenever the page is shown again.
  useEffect(
    () => () => {
      setSent(false);
      setFormError(null);
      reset();
    },
    [reset],
  );

  const onSubmit = form.handleSubmit(async (body) => {
    setFormError(null);
    try {
      await unwrap(apiClient.POST("/api/v1/auth/password/forgot", { body }));
      setSent(true);
    } catch (error) {
      setFormError(errorMessage(error));
    }
  });

  return (
    <AuthCard
      title="Reset your password"
      description="Enter your email and we will send you a link to choose a new password."
      data-testid="forgot-password-page"
      footer={
        <Link href="/login" className={linkClasses} data-testid="forgot-login-link">
          Back to sign in
        </Link>
      }
    >
      {sent ? (
        <div className="flex flex-col gap-4">
          <Alert tone="success" title="Check your inbox" data-testid="forgot-success">
            If an account exists for that email, a reset link is on its way. The link expires in 30 minutes.
          </Alert>
          <Button variant="secondary" onClick={() => setSent(false)} data-testid="forgot-send-another">
            Send another link
          </Button>
        </div>
      ) : (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="forgot-form">
          {formError ? (
            <Alert tone="danger" data-testid="forgot-error">
              {formError}
            </Alert>
          ) : null}
          <Input
            label="Email"
            type="email"
            autoComplete="email"
            error={errors.email?.message}
            data-testid="forgot-email"
            {...form.register("email")}
          />
          <Button type="submit" loading={isSubmitting} data-testid="forgot-submit">
            Send reset link
          </Button>
        </form>
      )}
    </AuthCard>
  );
}
