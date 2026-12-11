"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Alert, Button, Input } from "@/components/ui";
import { ApiError, applyFieldErrors, errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import { AuthCard, linkClasses } from "./AuthCard";
import { useAuth } from "./AuthContext";
import { DEFAULT_AFTER_LOGIN } from "./redirect";
import { PASSWORD_HINT, signupSchema } from "./schemas";

export function SignupForm() {
  const { signup, status } = useAuth();
  const router = useRouter();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useZodForm(signupSchema, {
    defaultValues: { fullName: "", email: "", password: "", confirmPassword: "" },
  });
  const { errors, isSubmitting } = form.formState;

  useEffect(() => {
    if (status === "authenticated") router.replace(DEFAULT_AFTER_LOGIN);
  }, [status, router]);

  const onSubmit = form.handleSubmit(async ({ fullName, email, password }) => {
    setFormError(null);
    try {
      await signup({ fullName, email, password });
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        form.setError("email", { type: "server", message: error.message });
      } else if (!applyFieldErrors(error, form.setError, ["fullName", "email", "password"])) {
        setFormError(errorMessage(error));
      }
    }
  });

  return (
    <AuthCard
      title="Create your account"
      description="New recruits can sign up here. Your manager will be assigned by an admin."
      data-testid="signup-page"
      footer={
        <p>
          Already have an account?{" "}
          <Link href="/login" className={linkClasses} data-testid="signup-login-link">
            Sign in
          </Link>
        </p>
      }
    >
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="signup-form">
        {formError ? (
          <Alert tone="danger" data-testid="signup-error">
            {formError}
          </Alert>
        ) : null}
        <Input
          label="Full name"
          autoComplete="name"
          error={errors.fullName?.message}
          data-testid="signup-full-name"
          {...form.register("fullName")}
        />
        <Input
          label="Email"
          type="email"
          autoComplete="email"
          error={errors.email?.message}
          data-testid="signup-email"
          {...form.register("email")}
        />
        <Input
          label="Password"
          type="password"
          autoComplete="new-password"
          hint={PASSWORD_HINT}
          error={errors.password?.message}
          data-testid="signup-password"
          {...form.register("password")}
        />
        <Input
          label="Confirm password"
          type="password"
          autoComplete="new-password"
          error={errors.confirmPassword?.message}
          data-testid="signup-confirm-password"
          {...form.register("confirmPassword")}
        />
        <Button type="submit" loading={isSubmitting} data-testid="signup-submit">
          Create account
        </Button>
      </form>
    </AuthCard>
  );
}
