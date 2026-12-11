"use client";

import { useState } from "react";
import { Alert, Badge, Button, Card, Input, PageHeader } from "@/components/ui";
import { apiClient } from "@/lib/api/client";
import { applyFieldErrors, errorMessage, unwrap } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import { useAuth, type UserProfile } from "./AuthContext";
import { PASSWORD_HINT, changePasswordSchema, profileSchema } from "./schemas";

const ROLE_LABELS: Record<UserProfile["role"], string> = { ADMIN: "Admin", MANAGER: "Manager", RECRUIT: "Recruit" };

type Message = { tone: "success" | "danger"; text: string } | null;

export function ProfileView() {
  const { user } = useAuth();
  if (!user) return null;
  return (
    <>
      <PageHeader title="Your profile" description="Your account details and password." />
      <div className="grid gap-6 lg:grid-cols-2">
        <ProfileDetails user={user} />
        <div className="flex flex-col gap-6">
          <ProfileNameForm user={user} />
          <ChangePasswordForm />
        </div>
      </div>
    </>
  );
}

function ProfileDetails({ user }: { user: UserProfile }) {
  const rows: [string, string, string][] = [
    ["Email", user.email, "profile-email"],
    ["Manager", user.managerName ?? "—", "profile-manager"],
    ["Start date", user.startDate ?? "—", "profile-start-date"],
  ];
  return (
    <Card data-testid="profile-details">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-lg font-semibold" data-testid="profile-full-name">
          {user.fullName}
        </h2>
        <Badge tone="info" data-testid="profile-role">
          {ROLE_LABELS[user.role]}
        </Badge>
      </div>
      <dl className="mt-4 grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
        {rows.map(([label, value, testId]) => (
          <div key={label} className="contents">
            <dt className="text-muted">{label}</dt>
            <dd className="break-all" data-testid={testId}>
              {value}
            </dd>
          </div>
        ))}
      </dl>
    </Card>
  );
}

function ProfileNameForm({ user }: { user: UserProfile }) {
  const { setUser } = useAuth();
  const [message, setMessage] = useState<Message>(null);
  const form = useZodForm(profileSchema, { defaultValues: { fullName: user.fullName } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (body) => {
    setMessage(null);
    try {
      const updated = await unwrap(apiClient.PUT("/api/v1/auth/me", { body }));
      setUser(updated);
      form.reset({ fullName: updated.fullName });
      setMessage({ tone: "success", text: "Profile saved." });
    } catch (error) {
      if (!applyFieldErrors(error, form.setError, ["fullName"])) {
        setMessage({ tone: "danger", text: errorMessage(error) });
      }
    }
  });

  return (
    <Card>
      <h2 className="text-lg font-semibold">Edit profile</h2>
      <form onSubmit={onSubmit} noValidate className="mt-4 flex flex-col gap-4" data-testid="profile-form">
        {message ? (
          <Alert tone={message.tone} data-testid="profile-message">
            {message.text}
          </Alert>
        ) : null}
        <Input
          label="Full name"
          autoComplete="name"
          error={errors.fullName?.message}
          data-testid="profile-full-name-input"
          {...form.register("fullName")}
        />
        <Button type="submit" loading={isSubmitting} className="self-start" data-testid="profile-save">
          Save
        </Button>
      </form>
    </Card>
  );
}

function ChangePasswordForm() {
  const [message, setMessage] = useState<Message>(null);
  const form = useZodForm(changePasswordSchema, {
    defaultValues: { currentPassword: "", newPassword: "", confirmPassword: "" },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async ({ currentPassword, newPassword }) => {
    setMessage(null);
    try {
      await unwrap(apiClient.POST("/api/v1/auth/password/change", { body: { currentPassword, newPassword } }));
      form.reset();
      setMessage({ tone: "success", text: "Password changed." });
    } catch (error) {
      if (!applyFieldErrors(error, form.setError, ["currentPassword", "newPassword"])) {
        setMessage({ tone: "danger", text: errorMessage(error) });
      }
    }
  });

  return (
    <Card>
      <h2 className="text-lg font-semibold">Change password</h2>
      <form onSubmit={onSubmit} noValidate className="mt-4 flex flex-col gap-4" data-testid="password-form">
        {message ? (
          <Alert tone={message.tone} data-testid="password-message">
            {message.text}
          </Alert>
        ) : null}
        <Input
          label="Current password"
          type="password"
          autoComplete="current-password"
          error={errors.currentPassword?.message}
          data-testid="password-current"
          {...form.register("currentPassword")}
        />
        <Input
          label="New password"
          type="password"
          autoComplete="new-password"
          hint={PASSWORD_HINT}
          error={errors.newPassword?.message}
          data-testid="password-new"
          {...form.register("newPassword")}
        />
        <Input
          label="Confirm new password"
          type="password"
          autoComplete="new-password"
          error={errors.confirmPassword?.message}
          data-testid="password-confirm"
          {...form.register("confirmPassword")}
        />
        <Button type="submit" loading={isSubmitting} className="self-start" data-testid="password-save">
          Change password
        </Button>
      </form>
    </Card>
  );
}
