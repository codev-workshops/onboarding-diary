import { zodResolver } from '@hookform/resolvers/zod';
import { PASSWORD_MIN_LENGTH, ROLE_LABELS, shiftIsoDate } from '@onboarding-diary/shared';
import { useEffect, useMemo, useState } from 'react';
import { useForm } from 'react-hook-form';
import { toast } from 'sonner';
import { useAuth, useCurrentUser } from '../auth/auth-context';
import { Button } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { FormAlert } from '../components/ui/FormAlert';
import { TextField } from '../components/ui/TextField';
import { changePassword, updateMe } from '../lib/api';
import { localTodayIso } from '../lib/dates';
import { applyServerErrors } from '../lib/form-errors';
import { ChangePasswordForm, profileFormFor } from '../lib/form-schemas';
import { useUnsavedChangesPrompt } from '../lib/use-unsaved-changes';
import { PageHeader } from './PageHeader';

function ReadOnlyField({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-sm font-medium text-slate-800">{label}</dt>
      <dd className="mt-1 text-sm text-slate-600">{value}</dd>
    </div>
  );
}

function DetailsForm({ onDirtyChange }: { onDirtyChange: (dirty: boolean) => void }) {
  const user = useCurrentUser();
  const { setUser } = useAuth();
  const [formError, setFormError] = useState<string | null>(null);
  const today = localTodayIso();
  const {
    register,
    handleSubmit,
    reset,
    setError,
    formState: { errors, isSubmitting, isDirty, dirtyFields },
  } = useForm({
    resolver: useMemo(() => zodResolver(profileFormFor(user.startDate)), [user.startDate]),
    defaultValues: { name: user.name, department: user.department, startDate: user.startDate },
  });
  useEffect(() => onDirtyChange(isDirty), [isDirty, onDirtyChange]);

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null);
    try {
      // Only changed fields are sent, so a stale tab can't revert edits saved elsewhere.
      const changes = Object.fromEntries(
        Object.entries(values).filter(([field]) => dirtyFields[field as keyof typeof values]),
      );
      const updated = await updateMe(changes);
      setUser(updated);
      reset({ name: updated.name, department: updated.department, startDate: updated.startDate });
      toast.success('Profile saved');
    } catch (error) {
      setFormError(applyServerErrors(error, setError, ['name', 'department', 'startDate']));
    }
  });

  return (
    <Card title="Your details">
      <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
        <dl className="grid gap-4 sm:grid-cols-3">
          <ReadOnlyField label="Email" value={user.email} />
          <ReadOnlyField label="Role" value={ROLE_LABELS[user.role]} />
          <ReadOnlyField label="Manager" value={user.manager?.name ?? 'Not assigned'} />
        </dl>
        <FormAlert message={formError} />
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField
            label="Full name"
            autoComplete="name"
            error={errors.name?.message}
            {...register('name')}
          />
          <TextField
            label="Department"
            error={errors.department?.message}
            {...register('department')}
          />
          <TextField
            label="Start date"
            type="date"
            min={shiftIsoDate(today, { years: -1 })}
            max={shiftIsoDate(today, { months: 6 })}
            error={errors.startDate?.message}
            {...register('startDate')}
          />
        </div>
        <div>
          <Button type="submit" isLoading={isSubmitting} disabled={!isDirty}>
            Save changes
          </Button>
        </div>
      </form>
    </Card>
  );
}

const EMPTY_PASSWORDS = { currentPassword: '', newPassword: '', confirmPassword: '' };

function PasswordForm({ onDirtyChange }: { onDirtyChange: (dirty: boolean) => void }) {
  const [formError, setFormError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    reset,
    setError,
    formState: { errors, isSubmitting, isDirty },
  } = useForm({ resolver: zodResolver(ChangePasswordForm), defaultValues: EMPTY_PASSWORDS });
  useEffect(() => onDirtyChange(isDirty), [isDirty, onDirtyChange]);

  const onSubmit = handleSubmit(async ({ confirmPassword: _, ...body }) => {
    setFormError(null);
    try {
      await changePassword(body);
      reset(EMPTY_PASSWORDS);
      toast.success('Password changed. Your other devices have been signed out.');
    } catch (error) {
      setFormError(applyServerErrors(error, setError, ['currentPassword', 'newPassword']));
    }
  });

  return (
    <Card
      title="Change password"
      description="Changing your password signs you out on every other device."
    >
      <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
        <FormAlert message={formError} />
        <TextField
          label="Current password"
          type="password"
          autoComplete="current-password"
          error={errors.currentPassword?.message}
          {...register('currentPassword')}
        />
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField
            label="New password"
            type="password"
            autoComplete="new-password"
            hint={`At least ${PASSWORD_MIN_LENGTH} characters.`}
            error={errors.newPassword?.message}
            {...register('newPassword')}
          />
          <TextField
            label="Confirm new password"
            type="password"
            autoComplete="new-password"
            error={errors.confirmPassword?.message}
            {...register('confirmPassword')}
          />
        </div>
        <div>
          <Button type="submit" isLoading={isSubmitting}>
            Change password
          </Button>
        </div>
      </form>
    </Card>
  );
}

// A router allows one blocker, so the page owns the prompt for both forms.
export function ProfilePage() {
  const [detailsDirty, setDetailsDirty] = useState(false);
  const [passwordDirty, setPasswordDirty] = useState(false);
  useUnsavedChangesPrompt(detailsDirty || passwordDirty);

  return (
    <>
      <PageHeader title="Profile" />
      <div className="flex flex-col gap-6">
        <DetailsForm onDirtyChange={setDetailsDirty} />
        <PasswordForm onDirtyChange={setPasswordDirty} />
      </div>
    </>
  );
}
