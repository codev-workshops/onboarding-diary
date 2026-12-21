import { forwardRef, type TextareaHTMLAttributes, useId } from 'react';
import { cn } from '../../lib/cn';

export interface TextAreaFieldProps extends TextareaHTMLAttributes<HTMLTextAreaElement> {
  label: string;
  error?: string;
  /** Shows "length / maxLength" under the field. */
  length?: number;
  maxLength: number;
}

export const TextAreaField = forwardRef<HTMLTextAreaElement, TextAreaFieldProps>(
  function TextAreaField({ label, error, length = 0, maxLength, className, id, ...props }, ref) {
    const generatedId = useId();
    const fieldId = id ?? generatedId;
    return (
      <div className={cn('flex flex-col gap-1.5', className)}>
        <label htmlFor={fieldId} className="text-sm font-medium text-slate-800">
          {label}
        </label>
        <textarea
          ref={ref}
          id={fieldId}
          rows={5}
          aria-invalid={error ? true : undefined}
          aria-describedby={`${fieldId}-count${error ? ` ${fieldId}-error` : ''}`}
          className={cn(
            'rounded-lg border bg-white px-3 py-2 text-base text-slate-900 sm:text-sm',
            'focus:outline-2 focus:outline-offset-0 focus:outline-indigo-600',
            error ? 'border-red-500' : 'border-slate-300',
          )}
          {...props}
        />
        <div className="flex justify-between gap-2 text-sm">
          <p id={`${fieldId}-error`} className="text-red-600">
            {error}
          </p>
          <p
            id={`${fieldId}-count`}
            className={cn(
              'shrink-0 text-xs',
              length > maxLength ? 'text-red-600' : 'text-slate-500',
            )}
          >
            {length} / {maxLength}
          </p>
        </div>
      </div>
    );
  },
);
