import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { ErrorBanner } from '../components/Card'
import { Input } from '../components/Input'
import { rules, today, useForm } from '../components/useForm'

function AuthCard({ title, subtitle, children }: { title: string; subtitle: string; children: ReactNode }) {
  return (
    <div className="flex min-h-screen items-center justify-center p-4">
      <div className="w-full max-w-md rounded-box bg-card p-8 shadow-float">
        <p className="text-10 font-semibold tracking-wide text-muted uppercase">Onboarding Diary</p>
        <h1 className="mt-2 text-20 font-bold text-heading">{title}</h1>
        <p className="mt-1 mb-6 text-14 text-muted">{subtitle}</p>
        {children}
      </div>
    </div>
  )
}

/** Only allow in-app relative redirects (no open redirect). */
const safeReturnTo = (value: string | null) => (value && value.startsWith('/') && !value.startsWith('//') ? value : '/')

export function LoginPage() {
  const { user, login, sessionExpired } = useAuth()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const form = useForm({ email: '', password: '' }, { email: rules.all(rules.required('your email address'), rules.email), password: rules.required('your password') })

  if (user) return <Navigate to={safeReturnTo(params.get('returnTo'))} replace />

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!form.validateAll()) return
    setBusy(true)
    try {
      await login(form.values.email.trim(), form.values.password)
      navigate(safeReturnTo(params.get('returnTo')), { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Login failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthCard title="Welcome back" subtitle="Log in to continue your onboarding diary.">
      <ErrorBanner message={error ?? (sessionExpired ? 'Your session has expired. Please log in again.' : null)} />
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        <Input label="Email" type="email" autoComplete="email" value={form.values.email} error={form.errors.email}
          onChange={(e) => form.set('email', e.target.value)} onBlur={() => form.blur('email')} />
        <Input label="Password" type="password" autoComplete="current-password" value={form.values.password} error={form.errors.password}
          onChange={(e) => form.set('password', e.target.value)} onBlur={() => form.blur('password')} />
        <Button type="submit" fullWidth disabled={busy}>
          {busy ? 'Logging in…' : 'Log in'}
        </Button>
      </form>
      <p className="mt-6 text-center text-14 text-muted">
        New here?{' '}
        <Link to="/register" className="focus-ring font-semibold text-link hover:underline">
          Create an account
        </Link>
      </p>
    </AuthCard>
  )
}

export function RegisterPage() {
  const { user, register } = useAuth()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const form = useForm(
    { fullName: '', email: '', password: '', department: '', startDate: today() },
    {
      fullName: rules.all(rules.required('your full name'), (v) => (v.trim().length < 2 ? 'Please enter at least 2 characters' : undefined), rules.max(100)),
      email: rules.all(rules.required('your email address'), rules.email),
      password: rules.password,
      department: rules.all(rules.required('your department'), rules.max(100)),
      startDate: rules.required('your start date'),
    },
  )

  if (user) return <Navigate to="/" replace />

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!form.validateAll()) return
    setBusy(true)
    try {
      const v = form.values
      await register({ email: v.email.trim(), password: v.password, fullName: v.fullName.trim(), department: v.department.trim(), startDate: v.startDate })
      navigate('/', { replace: true })
    } catch (err) {
      if (err instanceof ApiError) {
        form.setServerErrors(err.fieldErrors)
        setError(err.message)
      } else setError('Sign-up failed.')
    } finally {
      setBusy(false)
    }
  }

  const field = (name: string, label: string, type = 'text', autoComplete?: string, hint?: string) => (
    <Input label={label} type={type} autoComplete={autoComplete} hint={hint} value={form.values[name]} error={form.errors[name]}
      onChange={(e) => form.set(name, e.target.value)} onBlur={() => form.blur(name)} />
  )

  return (
    <AuthCard title="Create your account" subtitle="Start documenting your onboarding journey.">
      <ErrorBanner message={error} />
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {field('fullName', 'Full name', 'text', 'name')}
        {field('email', 'Email', 'email', 'email')}
        {field('password', 'Password', 'password', 'new-password', 'At least 8 characters, including a letter and a digit.')}
        {field('department', 'Department', 'text', 'organization-title')}
        {field('startDate', 'Start date', 'date')}
        <Button type="submit" fullWidth disabled={busy}>
          {busy ? 'Creating account…' : 'Create account'}
        </Button>
      </form>
      <p className="mt-6 text-center text-14 text-muted">
        Already have an account?{' '}
        <Link to="/login" className="focus-ring font-semibold text-link hover:underline">
          Log in
        </Link>
      </p>
    </AuthCard>
  )
}
