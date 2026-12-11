"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { Alert, Button, Input } from "@/components/ui";
import { errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import { AuthCard, linkClasses } from "./AuthCard";
import { useAuth } from "./AuthContext";
import { safeNext } from "./redirect";
import { loginSchema } from "./schemas";

export function LoginForm() {
  const { login, status } = useAuth();
  const router = useRouter();
  const searchParams = useSearchParams();
  const next = safeNext(searchParams.get("next"));
  const [formError, setFormError] = useState<string | null>(null);
  const form = useZodForm(loginSchema, { defaultValues: { email: "", password: "" } });
  const { errors, isSubmitting } = form.formState;

  useEffect(() => {
    if (status === "authenticated") router.replace(next);
  }, [status, next, router]);

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      await login(values);
    } catch (error) {
      setFormError(errorMessage(error));
    }
  });

  return (
    <AuthCard
      title="Sign in"
      description="Welcome back to your onboarding diary."
      data-testid="login-page"
      footer={
        <>
          <Link href="/forgot-password" className={linkClasses} data-testid="login-forgot-link">
            Forgot your password?
          </Link>
          <p>
            New here?{" "}
            <Link href="/signup" className={linkClasses} data-testid="login-signup-link">
              Create an account
            </Link>
          </p>
        </>
      }
    >
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="login-form">
        {formError ? (
          <Alert tone="danger" data-testid="login-error">
            {formError}
          </Alert>
        ) : null}
        <Input
          label="Email"
          type="email"
          autoComplete="email"
          error={errors.email?.message}
          data-testid="login-email"
          {...form.register("email")}
        />
        <Input
          label="Password"
          type="password"
          autoComplete="current-password"
          error={errors.password?.message}
          data-testid="login-password"
          {...form.register("password")}
        />
        <Button type="submit" loading={isSubmitting} data-testid="login-submit">
          Sign in
        </Button>
      </form>
    </AuthCard>
  );
}
