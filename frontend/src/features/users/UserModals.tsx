"use client";

import { useState } from "react";
import { useWatch } from "react-hook-form";
import { Alert, Button, Input, Modal, Select } from "@/components/ui";
import { applyFieldErrors, errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import {
  assignManager,
  createUser,
  triggerPasswordReset,
  updateUser,
  updateUserStatus,
  type Role,
  type UserProfile,
} from "./api";
import {
  PASSWORD_HINT,
  assignManagerSchema,
  createUserSchema,
  editUserSchema,
  type AssignManagerValues,
  type CreateUserValues,
  type EditUserValues,
} from "./schemas";

const ROLE_OPTIONS: { value: Role; label: string }[] = [
  { value: "RECRUIT", label: "Recruit" },
  { value: "MANAGER", label: "Manager" },
  { value: "ADMIN", label: "Admin" },
];

function managerOptions(managers: UserProfile[]) {
  return managers.map((manager) => ({ value: String(manager.id), label: manager.fullName }));
}

export function CreateUserModal({
  open,
  onClose,
  managers,
  onCreated,
}: {
  open: boolean;
  onClose: () => void;
  managers: UserProfile[];
  onCreated: (user: UserProfile) => void;
}) {
  return (
    <Modal open={open} title="Create user" onClose={onClose} data-testid="create-user-modal">
      {open ? <CreateUserForm managers={managers} onClose={onClose} onCreated={onCreated} /> : null}
    </Modal>
  );
}

function CreateUserForm({
  managers,
  onClose,
  onCreated,
}: {
  managers: UserProfile[];
  onClose: () => void;
  onCreated: (user: UserProfile) => void;
}) {
  const [serverError, setServerError] = useState<string | null>(null);
  const form = useZodForm<CreateUserValues>(createUserSchema, {
    defaultValues: {
      fullName: "",
      email: "",
      role: "RECRUIT",
      managerId: "",
      startDate: "",
      temporaryPassword: "",
    },
  });
  const selectedRole = useWatch({ control: form.control, name: "role" });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (values) => {
    setServerError(null);
    try {
      const created = await createUser({
        fullName: values.fullName,
        email: values.email,
        role: values.role,
        managerId: values.role === "RECRUIT" && values.managerId ? Number(values.managerId) : null,
        startDate: values.startDate || null,
        temporaryPassword: values.temporaryPassword,
      });
      onCreated(created);
    } catch (error) {
      if (
        !applyFieldErrors(error, form.setError, [
          "fullName",
          "email",
          "role",
          "managerId",
          "startDate",
          "temporaryPassword",
        ])
      ) {
        setServerError(errorMessage(error));
      }
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="create-user-form">
      {serverError ? (
        <Alert tone="danger" data-testid="create-user-error">
          {serverError}
        </Alert>
      ) : null}
      <Input
        label="Full name"
        autoComplete="name"
        error={errors.fullName?.message}
        data-testid="create-user-full-name"
        {...form.register("fullName")}
      />
      <Input
        label="Email"
        type="email"
        autoComplete="email"
        error={errors.email?.message}
        data-testid="create-user-email"
        {...form.register("email")}
      />
      <Select
        label="Role"
        options={ROLE_OPTIONS}
        error={errors.role?.message}
        data-testid="create-user-role"
        {...form.register("role")}
      />
      {selectedRole === "RECRUIT" ? (
        <Select
          label="Manager"
          placeholder="Unassigned"
          options={managerOptions(managers)}
          error={errors.managerId?.message}
          data-testid="create-user-manager"
          {...form.register("managerId")}
        />
      ) : null}
      <Input
        label="Start date"
        type="date"
        error={errors.startDate?.message}
        data-testid="create-user-start-date"
        {...form.register("startDate")}
      />
      <Input
        label="Temporary password"
        type="password"
        autoComplete="new-password"
        hint={PASSWORD_HINT}
        error={errors.temporaryPassword?.message}
        data-testid="create-user-password"
        {...form.register("temporaryPassword")}
      />
      <div className="mt-2 flex flex-wrap justify-end gap-2">
        <Button variant="secondary" onClick={onClose} data-testid="create-user-cancel">
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting} data-testid="create-user-submit">
          Create user
        </Button>
      </div>
    </form>
  );
}

export function EditUserModal({
  user,
  onClose,
  onUpdated,
}: {
  user: UserProfile | null;
  onClose: () => void;
  onUpdated: (user: UserProfile) => void;
}) {
  return (
    <Modal open={user !== null} title="Edit user" onClose={onClose} data-testid="edit-user-modal">
      {user ? <EditUserForm key={user.id} user={user} onClose={onClose} onUpdated={onUpdated} /> : null}
    </Modal>
  );
}

function EditUserForm({
  user,
  onClose,
  onUpdated,
}: {
  user: UserProfile;
  onClose: () => void;
  onUpdated: (user: UserProfile) => void;
}) {
  const [serverError, setServerError] = useState<string | null>(null);
  const form = useZodForm<EditUserValues>(editUserSchema, {
    defaultValues: {
      fullName: user.fullName,
      email: user.email,
      role: user.role,
      startDate: user.startDate ?? "",
    },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (values) => {
    setServerError(null);
    try {
      const updated = await updateUser(user.id, {
        fullName: values.fullName,
        email: values.email,
        role: values.role,
        startDate: values.startDate || null,
      });
      onUpdated(updated);
    } catch (error) {
      if (!applyFieldErrors(error, form.setError, ["fullName", "email", "role", "startDate"])) {
        setServerError(errorMessage(error));
      }
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="edit-user-form">
      {serverError ? (
        <Alert tone="danger" data-testid="edit-user-error">
          {serverError}
        </Alert>
      ) : null}
      <Input
        label="Full name"
        autoComplete="name"
        error={errors.fullName?.message}
        data-testid="edit-user-full-name"
        {...form.register("fullName")}
      />
      <Input
        label="Email"
        type="email"
        autoComplete="email"
        error={errors.email?.message}
        data-testid="edit-user-email"
        {...form.register("email")}
      />
      <Select
        label="Role"
        options={ROLE_OPTIONS}
        error={errors.role?.message}
        data-testid="edit-user-role"
        {...form.register("role")}
      />
      <Input
        label="Start date"
        type="date"
        error={errors.startDate?.message}
        data-testid="edit-user-start-date"
        {...form.register("startDate")}
      />
      <div className="mt-2 flex flex-wrap justify-end gap-2">
        <Button variant="secondary" onClick={onClose} data-testid="edit-user-cancel">
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting} data-testid="edit-user-submit">
          Save changes
        </Button>
      </div>
    </form>
  );
}

export function AssignManagerModal({
  user,
  managers,
  onClose,
  onAssigned,
}: {
  user: UserProfile | null;
  managers: UserProfile[];
  onClose: () => void;
  onAssigned: (user: UserProfile) => void;
}) {
  return (
    <Modal open={user !== null} title="Assign manager" onClose={onClose} data-testid="assign-manager-modal">
      {user ? (
        <AssignManagerForm key={user.id} user={user} managers={managers} onClose={onClose} onAssigned={onAssigned} />
      ) : null}
    </Modal>
  );
}

function AssignManagerForm({
  user,
  managers,
  onClose,
  onAssigned,
}: {
  user: UserProfile;
  managers: UserProfile[];
  onClose: () => void;
  onAssigned: (user: UserProfile) => void;
}) {
  const [serverError, setServerError] = useState<string | null>(null);
  const form = useZodForm<AssignManagerValues>(assignManagerSchema, {
    defaultValues: { managerId: user.managerId != null ? String(user.managerId) : "" },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (values) => {
    setServerError(null);
    try {
      const updated = await assignManager(user.id, {
        managerId: values.managerId ? Number(values.managerId) : null,
      });
      onAssigned(updated);
    } catch (error) {
      if (!applyFieldErrors(error, form.setError, ["managerId"])) {
        setServerError(errorMessage(error));
      }
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="assign-manager-form">
      {serverError ? (
        <Alert tone="danger" data-testid="assign-manager-error">
          {serverError}
        </Alert>
      ) : null}
      <p className="text-muted text-sm">
        Choose an active manager for <span className="text-foreground font-medium">{user.fullName}</span> ({user.email}
        ).
      </p>
      <Select
        label="Manager"
        placeholder="Unassigned"
        options={managerOptions(managers)}
        error={errors.managerId?.message}
        data-testid="assign-manager-select"
        {...form.register("managerId")}
      />
      <div className="mt-2 flex flex-wrap justify-end gap-2">
        <Button variant="secondary" onClick={onClose} data-testid="assign-manager-cancel">
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting} data-testid="assign-manager-submit">
          Save manager
        </Button>
      </div>
    </form>
  );
}

export function ConfirmStatusModal({
  user,
  onClose,
  onUpdated,
}: {
  user: UserProfile | null;
  onClose: () => void;
  onUpdated: (user: UserProfile) => void;
}) {
  const actionLabel = user && !user.active ? "Reactivate" : "Deactivate";
  return (
    <Modal open={user !== null} title={`${actionLabel} user`} onClose={onClose} data-testid="status-user-modal">
      {user ? <ConfirmStatusBody key={user.id} user={user} onClose={onClose} onUpdated={onUpdated} /> : null}
    </Modal>
  );
}

function ConfirmStatusBody({
  user,
  onClose,
  onUpdated,
}: {
  user: UserProfile;
  onClose: () => void;
  onUpdated: (user: UserProfile) => void;
}) {
  const [submitting, setSubmitting] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const willActivate = !user.active;
  const actionLabel = willActivate ? "Reactivate" : "Deactivate";

  const handleConfirm = async () => {
    setSubmitting(true);
    setServerError(null);
    try {
      const updated = await updateUserStatus(user.id, { active: willActivate });
      onUpdated(updated);
    } catch (error) {
      setServerError(errorMessage(error));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex flex-col gap-4">
      {serverError ? (
        <Alert tone="danger" data-testid="status-user-error">
          {serverError}
        </Alert>
      ) : null}
      <p className="text-muted text-sm">
        {willActivate
          ? `Reactivate ${user.fullName} (${user.email}) so they can sign in again?`
          : `Deactivate ${user.fullName} (${user.email})? They will immediately lose access, while their onboarding history is preserved.`}
      </p>
      <div className="mt-2 flex flex-wrap justify-end gap-2">
        <Button variant="secondary" onClick={onClose} data-testid="status-user-cancel">
          Cancel
        </Button>
        <Button
          variant={willActivate ? "primary" : "danger"}
          loading={submitting}
          onClick={handleConfirm}
          data-testid="status-user-confirm"
        >
          {actionLabel}
        </Button>
      </div>
    </div>
  );
}

export function ConfirmPasswordResetModal({
  user,
  onClose,
  onReset,
}: {
  user: UserProfile | null;
  onClose: () => void;
  onReset: (user: UserProfile) => void;
}) {
  return (
    <Modal open={user !== null} title="Trigger password reset" onClose={onClose} data-testid="reset-password-modal">
      {user ? <ConfirmPasswordResetBody key={user.id} user={user} onClose={onClose} onReset={onReset} /> : null}
    </Modal>
  );
}

function ConfirmPasswordResetBody({
  user,
  onClose,
  onReset,
}: {
  user: UserProfile;
  onClose: () => void;
  onReset: (user: UserProfile) => void;
}) {
  const [submitting, setSubmitting] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);

  const handleConfirm = async () => {
    setSubmitting(true);
    setServerError(null);
    try {
      await triggerPasswordReset(user.id);
      onReset(user);
    } catch (error) {
      setServerError(errorMessage(error));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex flex-col gap-4">
      {serverError ? (
        <Alert tone="danger" data-testid="reset-password-error">
          {serverError}
        </Alert>
      ) : null}
      <p className="text-muted text-sm">
        Issue a single-use password reset token for <span className="text-foreground font-medium">{user.fullName}</span>{" "}
        ({user.email})?
      </p>
      <div className="mt-2 flex flex-wrap justify-end gap-2">
        <Button variant="secondary" onClick={onClose} data-testid="reset-password-cancel">
          Cancel
        </Button>
        <Button loading={submitting} onClick={handleConfirm} data-testid="reset-password-confirm">
          Send reset link
        </Button>
      </div>
    </div>
  );
}
