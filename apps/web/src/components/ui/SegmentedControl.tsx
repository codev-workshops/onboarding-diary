import { forwardRef, type InputHTMLAttributes, useId } from 'react';
import { cn } from '../../lib/cn';

export interface SegmentedControlProps extends Omit<
  InputHTMLAttributes<HTMLInputElement>,
  'type' | 'value'
> {
  label: string;
  error?: string;
  /** `checkedClassName` styles the selected segment, e.g. to colour-code it. */
  options: ReadonlyArray<{ value: string; label: string; checkedClassName?: string }>;
}

/**
 * A radio group drawn as joined buttons. Spread React Hook Form's `register(name)` onto it; the
 * same props go to every radio, which is how RHF registers a radio group.
 */
export const SegmentedControl = forwardRef<HTMLInputElement, SegmentedControlProps>(
  function SegmentedControl({ label, error, options, className, ...inputProps }, ref) {
    const errorId = useId();
    return (
      <fieldset
        className={cn('flex flex-col gap-1.5', className)}
        aria-describedby={error ? errorId : undefined}
      >
        <legend className="mb-1.5 text-sm font-medium text-slate-800">{label}</legend>
        <div
          className={cn(
            'grid auto-cols-fr grid-flow-col overflow-hidden rounded-lg ring-1 ring-inset',
            error ? 'ring-red-500' : 'ring-slate-300',
          )}
        >
          {options.map((option, i) => (
            <label
              key={option.value}
              className={cn(
                'flex min-h-11 cursor-pointer items-center justify-center px-3 text-sm font-medium text-slate-700',
                'hover:bg-slate-50 has-[:focus-visible]:outline-2 has-[:focus-visible]:-outline-offset-2 has-[:focus-visible]:outline-indigo-600',
                'has-[:checked]:text-white',
                option.checkedClassName ?? 'has-[:checked]:bg-indigo-600',
                i > 0 && 'border-l border-slate-300',
              )}
            >
              <input
                ref={ref}
                type="radio"
                value={option.value}
                aria-invalid={error ? true : undefined}
                className="sr-only"
                {...inputProps}
              />
              {option.label}
            </label>
          ))}
        </div>
        {error && (
          <p id={errorId} className="text-sm text-red-600">
            {error}
          </p>
        )}
      </fieldset>
    );
  },
);
