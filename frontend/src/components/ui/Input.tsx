import type { InputHTMLAttributes, Ref } from "react";
import { FieldShell, useField, type FieldProps } from "./Field";

export type InputProps = Omit<InputHTMLAttributes<HTMLInputElement>, "className"> &
  FieldProps & { ref?: Ref<HTMLInputElement> };

export function Input({ label, error, hint, id, "data-testid": testId, ...props }: InputProps) {
  const field = useField(id, { label, error, hint, "data-testid": testId });
  return (
    <FieldShell label={label} hint={hint} error={error} {...field}>
      <input {...field.controlProps} {...props} />
    </FieldShell>
  );
}
