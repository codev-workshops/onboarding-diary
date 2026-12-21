import { zodResolver } from '@hookform/resolvers/zod';
import {
  type Issue,
  ISSUE_SEVERITY_LABELS,
  ISSUE_STATUS_LABELS,
  ISSUE_TEXT_MAX,
  type IssueSeverity,
  type IssueStatus,
  ResolveIssueRequest,
} from '@onboarding-diary/shared';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { toast } from 'sonner';
import { Badge, type BadgeTone } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { ConfirmDialog, Dialog } from '../../components/ui/Dialog';
import { FormAlert } from '../../components/ui/FormAlert';
import { TextAreaField } from '../../components/ui/TextAreaField';
import { applyServerErrors } from '../../lib/form-errors';
import { deleteIssue, issueKeys, updateIssue } from '../../lib/issues-api';
import { errorMessage } from '../tasks/task-format';

const SEVERITY_TONE: Record<IssueSeverity, BadgeTone> = {
  LOW: 'slate',
  MEDIUM: 'blue',
  HIGH: 'amber',
  CRITICAL: 'red',
};

const STATUS_TONE: Record<IssueStatus, BadgeTone> = {
  OPEN: 'amber',
  IN_PROGRESS: 'blue',
  RESOLVED: 'green',
};

export function SeverityBadge({ severity }: { severity: IssueSeverity }) {
  return <Badge tone={SEVERITY_TONE[severity]}>{ISSUE_SEVERITY_LABELS[severity]}</Badge>;
}

export function IssueStatusBadge({ status }: { status: IssueStatus }) {
  return <Badge tone={STATUS_TONE[status]}>{ISSUE_STATUS_LABELS[status]}</Badge>;
}

/** Spec §7.3 flow 3.3: a modal with only the resolution notes field. */
export function ResolveIssueDialog({ issue, onClose }: { issue: Issue; onClose: () => void }) {
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    control,
    formState: { errors },
  } = useForm({
    resolver: zodResolver(ResolveIssueRequest),
    defaultValues: { status: 'RESOLVED' as const, resolutionNotes: issue.resolutionNotes ?? '' },
  });
  const notes = useWatch({ control, name: 'resolutionNotes' });
  const mutation = useMutation({
    // Untouched notes aren't sent, so this can't overwrite notes saved since the dialog opened.
    mutationFn: ({ status, resolutionNotes }: ResolveIssueRequest) =>
      updateIssue(
        issue.id,
        resolutionNotes === issue.resolutionNotes ? { status } : { status, resolutionNotes },
      ),
    onSuccess: async () => {
      toast.success(`Resolved "${issue.title}"`);
      onClose();
      await queryClient.invalidateQueries({ queryKey: issueKeys.all });
    },
    onError: (error) => setFormError(applyServerErrors(error, setError, ['resolutionNotes'])),
  });

  return (
    <Dialog title="Resolve issue" onClose={onClose}>
      <form
        noValidate
        className="flex flex-col gap-4"
        onSubmit={handleSubmit((values) => {
          setFormError(null);
          return mutation.mutateAsync(values).catch(() => undefined);
        })}
      >
        <p className="text-sm text-slate-700">&ldquo;{issue.title}&rdquo;</p>
        <FormAlert message={formError} />
        <TextAreaField
          label="Resolution notes"
          maxLength={ISSUE_TEXT_MAX}
          length={notes.length}
          error={errors.resolutionNotes?.message}
          {...register('resolutionNotes')}
        />
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" isLoading={mutation.isPending}>
            Mark resolved
          </Button>
        </div>
      </form>
    </Dialog>
  );
}

export function DeleteIssueDialog({
  issue,
  onClose,
  onDeleted,
}: {
  issue: Issue;
  onClose: () => void;
  onDeleted?: () => void;
}) {
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: () => deleteIssue(issue.id),
    onSuccess: async () => {
      toast.success('Issue deleted');
      onClose();
      onDeleted?.();
      queryClient.removeQueries({ queryKey: issueKeys.detail(issue.id) });
      await queryClient.invalidateQueries({ queryKey: issueKeys.all });
    },
    onError: (error) => toast.error(errorMessage(error)),
  });

  return (
    <ConfirmDialog
      title="Delete issue?"
      message={
        <>&ldquo;{issue.title}&rdquo; will be permanently deleted. This can&apos;t be undone.</>
      }
      confirmLabel="Delete"
      isLoading={mutation.isPending}
      onConfirm={() => mutation.mutate()}
      onCancel={onClose}
    />
  );
}
