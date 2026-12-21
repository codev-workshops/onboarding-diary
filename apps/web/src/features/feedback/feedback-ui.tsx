import { type Feedback, FEEDBACK_TYPE_LABELS, type FeedbackType } from '@onboarding-diary/shared';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Badge, type BadgeTone } from '../../components/ui/Badge';
import { ConfirmDialog } from '../../components/ui/Dialog';
import { deleteFeedback, feedbackKeys } from '../../lib/feedback-api';
import { errorMessage } from '../tasks/task-format';

const TYPE_TONE: Record<FeedbackType, BadgeTone> = {
  POSITIVE: 'green',
  SUGGESTION: 'blue',
  CONCERN: 'amber',
};

export function FeedbackTypeBadge({ type }: { type: FeedbackType }) {
  return <Badge tone={TYPE_TONE[type]}>{FEEDBACK_TYPE_LABELS[type]}</Badge>;
}

export function DeleteFeedbackDialog({
  feedback,
  onClose,
  onDeleted,
}: {
  feedback: Feedback;
  onClose: () => void;
  onDeleted?: () => void;
}) {
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: () => deleteFeedback(feedback.id),
    onSuccess: async () => {
      toast.success('Feedback deleted');
      onClose();
      onDeleted?.();
      queryClient.removeQueries({ queryKey: feedbackKeys.detail(feedback.id) });
      await queryClient.invalidateQueries({ queryKey: feedbackKeys.all });
    },
    onError: (error) => toast.error(errorMessage(error)),
  });

  return (
    <ConfirmDialog
      title="Delete feedback?"
      message={
        <>
          &ldquo;{feedback.subject}&rdquo; will be permanently deleted. This can&apos;t be undone.
        </>
      }
      confirmLabel="Delete"
      isLoading={mutation.isPending}
      onConfirm={() => mutation.mutate()}
      onCancel={onClose}
    />
  );
}
