import { useState, type FormEvent } from 'react'
import { ApiError, apiSend } from '../api/client'
import type { User } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { Card, ErrorBanner, PageHeader } from '../components/Card'
import { Input } from '../components/Input'
import { useToast } from '../components/Toast'
import { rules, useForm } from '../components/useForm'

export function ProfilePage() {
  const { user } = useAuth()
  return <ProfileForm key={`${user!.id}|${user!.fullName}|${user!.department}|${user!.startDate}`} />
}

function ProfileForm() {
  const { user, setUser } = useAuth()
  const toast = useToast()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const form = useForm(
    { fullName: user!.fullName, department: user!.department, startDate: user!.startDate },
    {
      fullName: rules.all(rules.required('your full name'), rules.max(100)),
      department: rules.all(rules.required('your department'), rules.max(100)),
      startDate: rules.required('your start date'),
    },
  )

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!form.validateAll()) return
    setBusy(true)
    try {
      setUser(await apiSend<User>('PUT', '/profile', form.values))
      toast('Profile updated.')
    } catch (err) {
      if (err instanceof ApiError) {
        form.setServerErrors(err.fieldErrors)
        setError(err.message)
      } else setError('Update failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageHeader title="Profile" />
      <Card className="max-w-xl">
        <dl className="mb-6 grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 text-14">
          <dt className="font-semibold text-heading">Email</dt><dd className="text-ink">{user!.email}</dd>
          <dt className="font-semibold text-heading">Role</dt><dd className="text-ink">{user!.role}</dd>
          {user!.role === 'Recruit' && (<><dt className="font-semibold text-heading">Manager</dt><dd className="text-ink">{user!.managerName ?? 'Not assigned yet'}</dd></>)}
        </dl>
        <ErrorBanner message={error} />
        <form noValidate onSubmit={submit} className="flex flex-col gap-4">
          <Input label="Full name" value={form.values.fullName} error={form.errors.fullName} onChange={(e) => form.set('fullName', e.target.value)} onBlur={() => form.blur('fullName')} />
          <Input label="Department" value={form.values.department} error={form.errors.department} onChange={(e) => form.set('department', e.target.value)} onBlur={() => form.blur('department')} />
          <Input label="Start date" type="date" value={form.values.startDate} error={form.errors.startDate} onChange={(e) => form.set('startDate', e.target.value)} onBlur={() => form.blur('startDate')} />
          <Button type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save profile'}</Button>
        </form>
      </Card>
    </>
  )
}
