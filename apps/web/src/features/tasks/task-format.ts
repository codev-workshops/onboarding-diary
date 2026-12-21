import {
  PRIORITY_LABELS,
  TASK_CATEGORY_LABELS,
  TASK_STATUS_LABELS,
} from '@onboarding-diary/shared';
import { useLocation } from 'react-router-dom';
import { optionsFrom } from '../../components/ui/options';
import { ApiError } from '../../lib/api';

export const CATEGORY_OPTIONS = optionsFrom(TASK_CATEGORY_LABELS);
export const STATUS_OPTIONS = optionsFrom(TASK_STATUS_LABELS);
export const PRIORITY_OPTIONS = optionsFrom(PRIORITY_LABELS);

export function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong. Please try again.';
}

export function formatDate(iso: string): string {
  return new Date(`${iso}T00:00:00`).toLocaleDateString(undefined, {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

/** The task list with the filters it had when the user left it, if they came from it. */
export function useListPath(): string {
  const state = useLocation().state as { listSearch?: string } | null;
  return `/tasks${state?.listSearch ?? ''}`;
}
