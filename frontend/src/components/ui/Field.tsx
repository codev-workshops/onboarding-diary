import { useId, type ReactNode } from "react";

export const controlClasses =
  "rounded-control bg-surface text-foreground w-full border px-3 py-2 text-sm focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-primary disabled:cursor-not-allowed disabled:opacity-50";

export type FieldProps = {
  label: string;
  error?: string;
  hint?: string;
  "data-testid"?: string;
};

/** Label, hint and error wiring shared by Input, Textarea and Select. */
export function useField(id: string | undefined, { error, hint, "data-testid": testId }: FieldProps) {
  const generated = useId();
  const controlId = id ?? generated;
  const hintId = hint ? `${controlId}-hint` : undefined;
  const errorId = error ? `${controlId}-error` : undefined;
  return {
    controlId,
    controlProps: {
      id: controlId,
      "aria-invalid": error ? true : undefined,
      "aria-describedby": [hintId, errorId].filter(Boolean).join(" ") || undefined,
      "data-testid": testId,
      className: `${controlClasses} ${error ? "border-danger" : "border-border"}`,
    },
    hintId,
    errorId,
    errorTestId: testId ? `${testId}-error` : undefined,
  };
}

export function FieldShell({
  label,
  controlId,
  hint,
  hintId,
  error,
  errorId,
  errorTestId,
  children,
}: {
  label: string;
  controlId: string;
  hint?: string;
  hintId?: string;
  error?: string;
  errorId?: string;
  errorTestId?: string;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={controlId} className="text-sm font-medium">
        {label}
      </label>
      {children}
      {hint ? (
        <p id={hintId} className="text-muted text-xs">
          {hint}
        </p>
      ) : null}
      {error ? (
        <p id={errorId} className="text-danger text-sm" data-testid={errorTestId}>
          {error}
        </p>
      ) : null}
    </div>
  );
}
