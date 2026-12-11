import type { Ref, TextareaHTMLAttributes } from "react";
import { FieldShell, useField, type FieldProps } from "./Field";

export type TextareaProps = Omit<TextareaHTMLAttributes<HTMLTextAreaElement>, "className"> &
  FieldProps & { ref?: Ref<HTMLTextAreaElement> };

export function Textarea({ label, error, hint, id, rows = 4, "data-testid": testId, ...props }: TextareaProps) {
  const field = useField(id, { label, error, hint, "data-testid": testId });
  return (
    <FieldShell label={label} hint={hint} error={error} {...field}>
      <textarea rows={rows} {...field.controlProps} {...props} />
    </FieldShell>
  );
}
