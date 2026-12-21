import type { Note } from '@onboarding-diary/shared';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { ConfirmDialog } from '../../components/ui/Dialog';
import { cn } from '../../lib/cn';
import { deleteNote, noteKeys } from '../../lib/notes-api';
import { errorMessage } from '../tasks/task-format';

const CHIP =
  'inline-flex items-center rounded-full bg-indigo-50 px-2 py-0.5 text-xs font-medium text-indigo-800 ring-1 ring-indigo-200 ring-inset';

export function TagChips({
  tags,
  onSelect,
  className,
}: {
  tags: string[];
  /** Makes each chip a button, e.g. to filter the list by that tag. */
  onSelect?: (tag: string) => void;
  className?: string;
}) {
  if (tags.length === 0) return null;
  return (
    <ul aria-label="Tags" className={cn('flex flex-wrap gap-1.5', className)}>
      {tags.map((tag) => (
        <li key={tag}>
          {onSelect ? (
            <button
              type="button"
              aria-label={`Show notes tagged ${tag}`}
              onClick={() => onSelect(tag)}
              className={cn(
                CHIP,
                'hover:bg-indigo-100 focus-visible:outline-2 focus-visible:outline-indigo-600',
              )}
            >
              #{tag}
            </button>
          ) : (
            <span className={CHIP}>#{tag}</span>
          )}
        </li>
      ))}
    </ul>
  );
}

export function DeleteNoteDialog({
  note,
  onClose,
  onDeleted,
}: {
  note: Note;
  onClose: () => void;
  onDeleted?: () => void;
}) {
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: () => deleteNote(note.id),
    onSuccess: async () => {
      toast.success('Note deleted');
      onClose();
      onDeleted?.();
      queryClient.removeQueries({ queryKey: noteKeys.detail(note.id) });
      await queryClient.invalidateQueries({ queryKey: noteKeys.all });
    },
    onError: (error) => toast.error(errorMessage(error)),
  });

  return (
    <ConfirmDialog
      title="Delete note?"
      message={
        <>&ldquo;{note.title}&rdquo; will be permanently deleted. This can&apos;t be undone.</>
      }
      confirmLabel="Delete"
      isLoading={mutation.isPending}
      onConfirm={() => mutation.mutate()}
      onCancel={onClose}
    />
  );
}
