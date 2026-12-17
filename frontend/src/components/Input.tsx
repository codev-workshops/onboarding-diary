import { useId, type InputHTMLAttributes, type ReactNode, type TextareaHTMLAttributes } from 'react'

const control =
  'w-full rounded-box border bg-card px-4 py-3 text-16 text-ink placeholder:text-muted outline-none transition-colors ' +
  'focus:border-brand disabled:text-disabled disabled:cursor-not-allowed'

interface FieldProps {
  label: string
  error?: string
  hint?: string
}

function Field({ id, label, error, hint, children }: FieldProps & { id: string; children: ReactNode }) {
  return (
    <div className="flex flex-col">
      <label htmlFor={id} className="mb-2 text-14 font-semibold text-heading">
        {label}
      </label>
      {children}
      {error ? (
        <p id={`${id}-msg`} className="mt-1 text-12 text-alert">
          {error}
        </p>
      ) : (
        hint && (
          <p id={`${id}-msg`} className="mt-1 text-12 text-muted">
            {hint}
          </p>
        )
      )}
    </div>
  )
}

const a11y = (id: string, error?: string, hint?: string) => ({
  'aria-invalid': error ? true : undefined,
  'aria-describedby': error || hint ? `${id}-msg` : undefined,
})

export function Input({ label, error, hint, id: idProp, className = '', ...rest }: FieldProps & InputHTMLAttributes<HTMLInputElement>) {
  const autoId = useId()
  const id = idProp ?? autoId
  return (
    <Field id={id} label={label} error={error} hint={hint}>
      <input id={id} className={`${control} ${error ? 'border-alert' : 'border-line'} ${className}`} {...a11y(id, error, hint)} {...rest} />
    </Field>
  )
}

export function TextArea({ label, error, hint, id: idProp, className = '', ...rest }: FieldProps & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  const autoId = useId()
  const id = idProp ?? autoId
  return (
    <Field id={id} label={label} error={error} hint={hint}>
      <textarea id={id} rows={4} className={`${control} ${error ? 'border-alert' : 'border-line'} ${className}`} {...a11y(id, error, hint)} {...rest} />
    </Field>
  )
}
