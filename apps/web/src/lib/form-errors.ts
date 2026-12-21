import type { FieldValues, Path, UseFormSetError } from 'react-hook-form';
import { ApiError } from './api';

/**
 * Shows the API's field errors inline. Returns the message to show above the form for anything
 * that couldn't be attached to a field, or `null` when every error was placed.
 */
export function applyServerErrors<T extends FieldValues>(
  error: unknown,
  setError: UseFormSetError<T>,
  fields: ReadonlyArray<Path<T>>,
): string | null {
  if (!(error instanceof ApiError)) return 'Something went wrong. Please try again.';
  const unplaced = error.details.filter((detail) => {
    if (!fields.includes(detail.field as Path<T>)) return true;
    setError(detail.field as Path<T>, { type: 'server', message: detail.message });
    return false;
  });
  if (error.details.length > 0 && unplaced.length === 0) return null;
  return unplaced[0]?.message ?? error.message;
}
