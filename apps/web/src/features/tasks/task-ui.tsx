import {
  PRIORITY_LABELS,
  type Priority,
  TASK_STATUS_LABELS,
  type Task,
  type TaskStatus,
} from '@onboarding-diary/shared';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Badge, type BadgeTone } from '../../components/ui/Badge';
import { ConfirmDialog } from '../../components/ui/Dialog';
import { deleteTask, taskKeys, updateTask } from '../../lib/tasks-api';
import { cn } from '../../lib/cn';
import { errorMessage, STATUS_OPTIONS } from './task-format';

const PRIORITY_TONE: Record<Priority, BadgeTone> = {
  HIGH: 'red',
  MEDIUM: 'amber',
  LOW: 'slate',
};

const STATUS_TONE: Record<TaskStatus, BadgeTone> = {
  TODO: 'slate',
  IN_PROGRESS: 'blue',
  DONE: 'green',
};

export function PriorityBadge({ priority }: { priority: Priority }) {
  return <Badge tone={PRIORITY_TONE[priority]}>{PRIORITY_LABELS[priority]}</Badge>;
}

export function StatusBadge({ status }: { status: TaskStatus }) {
  return <Badge tone={STATUS_TONE[status]}>{TASK_STATUS_LABELS[status]}</Badge>;
}

/** Quick status change from a list row (spec §7.3, flow 2.3). */
export function StatusSelect({ task, className }: { task: Task; className?: string }) {
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: (status: TaskStatus) => updateTask(task.id, { status }),
    onSuccess: (updated) => {
      toast.success(
        `Marked "${updated.title}" as ${TASK_STATUS_LABELS[updated.status].toLowerCase()}`,
      );
      return queryClient.invalidateQueries({ queryKey: taskKeys.all });
    },
    onError: (error) => toast.error(errorMessage(error)),
  });

  return (
    <select
      aria-label={`Status of ${task.title}`}
      value={mutation.isPending ? mutation.variables : task.status}
      disabled={mutation.isPending}
      onChange={(event) => mutation.mutate(event.target.value as TaskStatus)}
      className={cn(
        'min-h-11 rounded-lg border border-slate-300 bg-white px-2 text-sm text-slate-900',
        'focus:outline-2 focus:outline-offset-0 focus:outline-indigo-600 disabled:opacity-60',
        className,
      )}
    >
      {STATUS_OPTIONS.map((o) => (
        <option key={o.value} value={o.value}>
          {o.label}
        </option>
      ))}
    </select>
  );
}

export function DeleteTaskDialog({
  task,
  onClose,
  onDeleted,
}: {
  task: Task;
  onClose: () => void;
  onDeleted?: () => void;
}) {
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: () => deleteTask(task.id),
    onSuccess: async () => {
      toast.success('Task deleted');
      onClose();
      onDeleted?.();
      queryClient.removeQueries({ queryKey: taskKeys.detail(task.id) });
      await queryClient.invalidateQueries({ queryKey: taskKeys.all });
    },
    onError: (error) => toast.error(errorMessage(error)),
  });

  return (
    <ConfirmDialog
      title="Delete task?"
      message={
        <>&ldquo;{task.title}&rdquo; will be permanently deleted. This can&apos;t be undone.</>
      }
      confirmLabel="Delete"
      isLoading={mutation.isPending}
      onConfirm={() => mutation.mutate()}
      onCancel={onClose}
    />
  );
}
