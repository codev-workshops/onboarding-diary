import { zodResolver } from '@hookform/resolvers/zod';
import {
  type PublicUser,
  ROLE_LABELS,
  shiftIsoDate,
  type UpdateUserRequest,
} from '@onboarding-diary/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useAuth, useCurrentUser } from '../../auth/auth-context';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { ConfirmDialog } from '../../components/ui/Dialog';
import { FormAlert } from '../../components/ui/FormAlert';
import { optionsFrom } from '../../components/ui/options';
import { SelectField } from '../../components/ui/SelectField';
import { TextField } from '../../components/ui/TextField';
import { localTodayIso } from '../../lib/dates';
import { applyServerErrors } from '../../lib/form-errors';
import { type UserFormInput, userFormFor } from '../../lib/form-schemas';
import { useUnsavedChangesPrompt } from '../../lib/use-unsaved-changes';
import { getUser, recruitKeys, updateUser, userKeys } from '../../lib/users-api';
import { PageHeader } from '../../pages/PageHeader';
import { EntryLoadState } from '../entries/EntryList';
import { useEntryListPath } from '../entries/entry-list';
import { InactiveBadge } from '../recruits/recruit-ui';
import { errorMessage } from '../tasks/task-format';
import { useManagers } from './use-managers';

const ROLE_OPTIONS = optionsFrom(ROLE_LABELS);

function formValues(user: PublicUser): UserFormInput {
  return {
    role: user.role,
    department: user.department,
    startDate: user.startDate,
    managerId: user.manager?.id ?? '',
  };
}

function useRefreshUserLists() {
  const queryClient = useQueryClient();
  return (updated: PublicUser) => {
    queryClient.setQueryData(userKeys.detail(updated.id), updated);
    return Promise.all([
      queryClient.invalidateQueries({ queryKey: userKeys.all }),
      queryClient.invalidateQueries({ queryKey: recruitKeys.all }),
    ]);
  };
}

function DetailsForm({ user }: { user: PublicUser }) {
  const currentUser = useCurrentUser();
  const { setUser } = useAuth();
  const navigate = useNavigate();
  const refresh = useRefreshUserLists();
  const managers = useManagers().data ?? [];
  const [formError, setFormError] = useState<string | null>(null);
  const [leaveTo, setLeaveTo] = useState<string | null>(null);
  const today = localTodayIso();
  const {
    register,
    handleSubmit,
    reset,
    setError,
    setValue,
    control,
    formState: { errors, isSubmitting, isDirty, dirtyFields },
  } = useForm({
    resolver: useMemo(() => zodResolver(userFormFor(user.startDate)), [user.startDate]),
    defaultValues: formValues(user),
  });
  useUnsavedChangesPrompt(isDirty && !leaveTo);
  // A self-demoted admin's new role is published only once this admin-only page has
  // unmounted; otherwise `RequireRole` would send them to Access denied first.
  const [demotedSelf, setDemotedSelf] = useState<PublicUser | null>(null);
  useEffect(() => {
    if (leaveTo) navigate(leaveTo, { replace: true });
  }, [leaveTo, navigate]);
  useEffect(
    () => () => {
      if (demotedSelf) setUser(demotedSelf);
    },
    [demotedSelf, setUser],
  );
  const role = useWatch({ control, name: 'role' });
  const isRecruit = role === 'RECRUIT';

  // Only active managers can be chosen; a deactivated current manager stays visible.
  const managerOptions = managers
    .filter((m) => m.id !== user.id && (m.isActive || m.id === user.manager?.id))
    .map((m) => ({ value: m.id, label: m.isActive ? m.name : `${m.name} (inactive)` }));

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null);
    // Only changed fields are sent, so a stale tab can't revert edits saved elsewhere.
    const body: UpdateUserRequest = {};
    if (dirtyFields.role) body.role = values.role;
    if (dirtyFields.department) body.department = values.department;
    if (dirtyFields.startDate) body.startDate = values.startDate;
    // A role other than Recruit clears the manager on the server.
    if (dirtyFields.managerId && values.role === 'RECRUIT') {
      body.managerId = values.managerId || null;
    }
    try {
      const updated = await updateUser(user.id, body);
      void refresh(updated);
      reset(formValues(updated));
      toast.success(`Saved ${updated.name}`);
      if (updated.id === currentUser.id) {
        if (updated.role === 'ADMIN') {
          setUser(updated);
        } else {
          setDemotedSelf(updated);
          setLeaveTo('/dashboard');
        }
      }
    } catch (error) {
      setFormError(
        applyServerErrors(error, setError, ['role', 'department', 'startDate', 'managerId']),
      );
    }
  });

  return (
    <Card title="Details">
      <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
        <FormAlert message={formError} />
        <div className="grid gap-4 sm:grid-cols-2">
          <SelectField
            label="Role"
            options={ROLE_OPTIONS}
            error={errors.role?.message}
            {...register('role', {
              onChange: (e: { target: { value: string } }) => {
                if (e.target.value !== 'RECRUIT') setValue('managerId', '', { shouldDirty: true });
              },
            })}
          />
          <SelectField
            label="Manager"
            emptyOption="Not assigned"
            options={managerOptions}
            disabled={!isRecruit}
            error={errors.managerId?.message}
            {...register('managerId')}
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
        {!isRecruit && (
          <p className="text-sm text-slate-600">
            Only recruits have a manager.
            {user.role === 'MANAGER' &&
              role !== 'MANAGER' &&
              ' Saving will also unassign this manager’s recruits.'}
          </p>
        )}
        <div>
          <Button type="submit" isLoading={isSubmitting} disabled={!isDirty}>
            Save changes
          </Button>
        </div>
      </form>
    </Card>
  );
}

function AccountStatus({ user }: { user: PublicUser }) {
  const isSelf = useCurrentUser().id === user.id;
  const refresh = useRefreshUserLists();
  const [confirming, setConfirming] = useState(false);
  const mutation = useMutation({
    mutationFn: () => updateUser(user.id, { isActive: !user.isActive }),
    onSuccess: (updated) => {
      setConfirming(false);
      toast.success(
        updated.isActive
          ? `${updated.name} can log in again`
          : `${updated.name} is deactivated and signed out`,
      );
      return refresh(updated);
    },
    onError: (error) => {
      setConfirming(false);
      toast.error(errorMessage(error));
    },
  });

  return (
    <Card
      title="Account status"
      description={
        user.isActive
          ? 'Active: this user can log in.'
          : 'Inactive: this user can’t log in. Their entries stay visible to managers and admins.'
      }
    >
      {isSelf && user.isActive ? (
        <p className="text-sm text-slate-600">You can’t deactivate your own account.</p>
      ) : (
        <Button
          variant={user.isActive ? 'danger' : 'secondary'}
          onClick={() => setConfirming(true)}
        >
          {user.isActive ? 'Deactivate' : 'Reactivate'}
        </Button>
      )}
      {confirming && (
        <ConfirmDialog
          title={user.isActive ? `Deactivate ${user.name}?` : `Reactivate ${user.name}?`}
          message={
            user.isActive
              ? 'They will be signed out everywhere and won’t be able to log in. Their entries are kept.'
              : 'They will be able to log in again.'
          }
          confirmLabel={user.isActive ? 'Deactivate' : 'Reactivate'}
          onConfirm={() => mutation.mutate()}
          onCancel={() => setConfirming(false)}
          isLoading={mutation.isPending}
        />
      )}
    </Card>
  );
}

/** Spec §7.7: an admin edits a user's role, department, start date, manager and status. */
export function UserEditPage() {
  const { id = '' } = useParams();
  const listPath = useEntryListPath('/admin/users');
  const query = useQuery({ queryKey: userKeys.detail(id), queryFn: () => getUser(id) });
  if (!query.isSuccess) {
    return (
      <EntryLoadState query={query} noun="User" listPath="/admin/users" listLabel="Back to users" />
    );
  }
  const user = query.data;

  return (
    <>
      <Link to={listPath} className="link mb-4 inline-flex items-center gap-1 text-sm">
        <ArrowLeft aria-hidden="true" className="size-4" />
        All users
      </Link>
      <div className="flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={user.name}
          description={
            <span className="inline-flex flex-wrap items-center gap-2">
              {user.email} <InactiveBadge isActive={user.isActive} />
            </span>
          }
        />
        <Link to={`/recruits/${user.id}/tasks`} className={buttonClasses('secondary')}>
          View entries
        </Link>
      </div>
      <div className="flex flex-col gap-6">
        <DetailsForm key={user.id} user={user} />
        <AccountStatus user={user} />
      </div>
    </>
  );
}
