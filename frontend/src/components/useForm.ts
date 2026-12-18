import { useState } from 'react'

export type Values = Record<string, string>
export type Validator = (value: string, all: Values) => string | undefined

/** Minimal form state: validates a field on blur and every field on submit (design-system INPUT.md). */
export function useForm(initial: Values, validators: Record<string, Validator | undefined>) {
  const [values, setValues] = useState<Values>(initial)
  const [errors, setErrors] = useState<Record<string, string | undefined>>({})

  const check = (name: string, all: Values) => validators[name]?.(all[name] ?? '', all)

  return {
    values,
    errors,
    reset: (next: Values) => {
      setValues(next)
      setErrors({})
    },
    set: (name: string, value: string) => {
      const next = { ...values, [name]: value }
      setValues(next)
      // Once a field shows an error, re-check as the user fixes it.
      if (errors[name]) setErrors((e) => ({ ...e, [name]: check(name, next) }))
    },
    blur: (name: string) => setErrors((e) => ({ ...e, [name]: check(name, values) })),
    /** Returns true when every field is valid. */
    validateAll: (fields: string[] = Object.keys(validators)) => {
      const next = Object.fromEntries(fields.map((f) => [f, check(f, values)]))
      setErrors(next)
      return Object.values(next).every((e) => !e)
    },
    setServerErrors: (fieldErrors: Record<string, string>) => setErrors((e) => ({ ...e, ...fieldErrors })),
  }
}

/** Local calendar date as YYYY-MM-DD, independent of browser locale data. */
export const isoDate = (d: Date) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

export const today = () => isoDate(new Date())

export const rules = {
  required:
    (label: string): Validator =>
    (v) =>
      v.trim() ? undefined : `Please enter ${label}`,
  max:
    (n: number): Validator =>
    (v) =>
      v.length > n ? `Please keep this under ${n} characters` : undefined,
  email: ((v) => (/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v.trim()) ? undefined : 'Please enter a valid email address')) as Validator,
  password: ((v) =>
    v.length >= 8 && v.length <= 100 && /\p{L}/u.test(v) && /\p{Nd}/u.test(v)
      ? undefined
      : 'Please use 8–100 characters with at least one letter and one digit') as Validator,
  all:
    (...validators: Validator[]): Validator =>
    (v, all) => {
      for (const validate of validators) {
        const error = validate(v, all)
        if (error) return error
      }
      return undefined
    },
}
