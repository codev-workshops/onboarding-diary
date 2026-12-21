import { zodResolver } from '@hookform/resolvers/zod';
import {
  type CreateIssueRequest,
  earliestEntryDate,
  type Issue,
  ISSUE_TEXT_MAX,
  ISSUE_TITLE_MAX,
  type UpdateIssueRequest,
} from '@onboarding-diary/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useCurrentUser } from '../../auth/auth-context';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { FormAlert } from '../../components/ui/FormAlert';
import { SelectField } from '../../components/ui/SelectField';
import { TextAreaField } from '../../components/ui/TextAreaField';
import { TextField } from '../../components/ui/TextField';
import { localTodayIso } from '../../lib/dates';
import { applyServerErrors } from '../../lib/form-errors';
import { createIssue, getIssue, issueKeys, updateIssue } from '../../lib/issues-api';
import { useUnsavedChangesPrompt } from '../../lib/use-unsaved-changes';
import { PageHeader } from '../../pages/PageHeader';
import { IssueLoadState } from './IssueLoadState';
import {
  ISSUE_STATUS_OPTIONS,
  issueFormFor,
  SEVERITY_OPTIONS,
  useIssueListPath,
} from './issue-format';

const FIELDS = ['date', 'title', 'description', 'severity', 'status', 'resolutionNotes'] as const;

function IssueForm({ issue }: { issue?: Issue }) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const listPath = useIssueListPath();
  const [formError, setFormError] = useState<string | null>(null);
  const [savedTo, setSavedTo] = useState<string | null>(null);
  const today = localTodayIso();
  const earliest = earliestEntryDate(user.startDate);
  const {
    register,
    handleSubmit,
    setError,
    control,
    formState: { errors, isDirty, dirtyFields },
  } = useForm({
    resolver: useMemo(
      () => zodResolver(issueFormFor(earliest, issue?.date)),
      [earliest, issue?.date],
    ),
    defaultValues: {
      date: issue?.date ?? today,
      title: issue?.title ?? '',
      description: issue?.description ?? '',
      severity: issue?.severity ?? '',
      status: issue?.status ?? 'OPEN',
      resolutionNotes: issue?.resolutionNotes ?? '',
    },
  });
  const [title, description, status, notes] = useWatch({
    control,
    name: ['title', 'description', 'status', 'resolutionNotes'],
  });
  const resolving = status === 'RESOLVED';
  useUnsavedChangesPrompt(isDirty && !savedTo);

  useEffect(() => {
    if (savedTo) navigate(savedTo);
  }, [savedTo, navigate]);

  const mutation = useMutation({
    mutationFn: (values: CreateIssueRequest) => {
      if (!issue) return createIssue(values);
      // Only changed fields, so an older tab can't revert edits saved elsewhere.
      const changes = Object.fromEntries(
        Object.entries(values).filter(([field]) => dirtyFields[field as keyof typeof values]),
      ) as UpdateIssueRequest;
      return updateIssue(issue.id, changes);
    },
    // Invalidate rather than write the result into the cache, so a save that finishes after
    // logout doesn't leave this recruit's issue there for the next user.
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: issueKeys.all });
      toast.success(issue ? 'Issue saved' : 'Issue logged');
      setSavedTo(listPath);
    },
    onError: (error) => setFormError(applyServerErrors(error, setError, FIELDS)),
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    return mutation.mutateAsync(values).catch(() => undefined);
  });

  return (
    <>
      <PageHeader title={issue ? 'Edit issue' : 'Log issue'} />
      <Card>
        <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
          <FormAlert message={formError} />
          <div className="grid gap-4 sm:grid-cols-3">
            <TextField
              label="Date"
              type="date"
              min={earliest}
              max={today}
              error={errors.date?.message}
              {...register('date')}
            />
            <SelectField
              label="Severity"
              emptyOption="Select a severity"
              options={SEVERITY_OPTIONS}
              error={errors.severity?.message}
              {...register('severity')}
            />
            <SelectField
              label="Status"
              options={ISSUE_STATUS_OPTIONS}
              error={errors.status?.message}
              {...register('status')}
            />
          </div>
          <TextField
            label="Title"
            maxLength={ISSUE_TITLE_MAX}
            hint={`${title.length} / ${ISSUE_TITLE_MAX}`}
            error={errors.title?.message}
            {...register('title')}
          />
          <TextAreaField
            label="Description"
            maxLength={ISSUE_TEXT_MAX}
            length={description.length}
            error={errors.description?.message}
            {...register('description')}
          />
          {/* Never hide notes that would still be submitted. */}
          {(resolving || !!issue?.resolutionNotes || !!notes) && (
            <TextAreaField
              label={resolving ? 'Resolution notes' : 'Resolution notes (optional)'}
              maxLength={ISSUE_TEXT_MAX}
              length={notes?.length ?? 0}
              error={errors.resolutionNotes?.message}
              {...register('resolutionNotes')}
            />
          )}
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Link to={listPath} className={buttonClasses('secondary')}>
              Cancel
            </Link>
            <Button
              type="submit"
              isLoading={mutation.isPending || !!savedTo}
              disabled={!!issue && !isDirty}
            >
              {issue ? 'Save changes' : 'Log issue'}
            </Button>
          </div>
        </form>
      </Card>
    </>
  );
}

function EditIssue({ id }: { id: string }) {
  const query = useQuery({ queryKey: issueKeys.detail(id), queryFn: () => getIssue(id) });
  return query.isSuccess ? <IssueForm issue={query.data} /> : <IssueLoadState query={query} />;
}

export function IssueFormPage() {
  const { id } = useParams();
  return id ? <EditIssue key={id} id={id} /> : <IssueForm />;
}
