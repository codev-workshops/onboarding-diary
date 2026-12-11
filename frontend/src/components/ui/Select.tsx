import type { Ref, SelectHTMLAttributes } from "react";
import { FieldShell, useField, type FieldProps } from "./Field";

export type SelectOption = { value: string; label: string };

export type SelectProps = Omit<SelectHTMLAttributes<HTMLSelectElement>, "className" | "children"> &
  FieldProps & {
    options: SelectOption[];
    /** Adds a first, empty option (e.g. "All statuses"). */
    placeholder?: string;
    ref?: Ref<HTMLSelectElement>;
  };

export function Select({ label, error, hint, id, options, placeholder, "data-testid": testId, ...props }: SelectProps) {
  const field = useField(id, { label, error, hint, "data-testid": testId });
  return (
    <FieldShell label={label} hint={hint} error={error} {...field}>
      <select {...field.controlProps} {...props}>
        {placeholder !== undefined ? <option value="">{placeholder}</option> : null}
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
    </FieldShell>
  );
}
