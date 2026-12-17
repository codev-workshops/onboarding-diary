import { useState, type FormEvent } from 'react'
import { ApiError, download, query } from '../api/client'
import { Button } from '../components/Button'
import { Card, ErrorBanner, PageHeader } from '../components/Card'
import { Dropdown } from '../components/Dropdown'
import { Input } from '../components/Input'
import { useToast } from '../components/Toast'
import { rules, today, useForm } from '../components/useForm'
import { useViewing } from '../components/Viewing'
import { NoRecruitSelected } from './EntryPage'

const TYPES = [
  { value: 'Combined', label: 'Combined (tasks, issues, feedback)' },
  { value: 'Tasks', label: 'Tasks' },
  { value: 'Issues', label: 'Issues' },
  { value: 'Feedback', label: 'Feedback' },
] as const
const FORMATS = [
  { value: 'Pdf', label: 'PDF' },
  { value: 'Csv', label: 'CSV (spreadsheet)' },
] as const

const monthAgo = () => {
  const d = new Date()
  d.setDate(d.getDate() - 30)
  return d.toLocaleDateString('en-CA')
}

export function ReportsPage() {
  const { recruitId, readOnly, recruits } = useViewing()
  const toast = useToast()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const form = useForm(
    { type: 'Combined', format: 'Pdf', from: monthAgo(), to: today() },
    {
      from: rules.required('a start date'),
      to: rules.all(rules.required('an end date'), (v, all) => (all.from && v < all.from ? 'Please choose an end date on or after the start date' : undefined)),
    },
  )

  if (recruitId === null) return <NoRecruitSelected />
  const name = readOnly ? recruits.find((r) => r.id === recruitId)?.fullName : 'yourself'

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!form.validateAll()) return
    setBusy(true)
    try {
      const { type, format, from, to } = form.values
      await download(`/reports${query({ type, format, from, to, recruitId: readOnly ? recruitId : null })}`, `onboarding-report.${format.toLowerCase()}`)
      toast('Report downloaded.')
    } catch (err) {
      if (err instanceof ApiError) {
        form.setServerErrors(err.fieldErrors)
        setError(err.message)
      } else setError('Download failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageHeader title="Reports" subtitle={`Download an onboarding report for ${name}.`} />
      <Card className="max-w-xl">
        <ErrorBanner message={error} />
        <form noValidate onSubmit={submit} className="flex flex-col gap-4">
          <Dropdown label="Report type" value={form.values.type} options={TYPES} onChange={(v) => form.set('type', v)} />
          <div className="grid gap-4 sm:grid-cols-2">
            <Input label="From" type="date" value={form.values.from} error={form.errors.from} onChange={(e) => form.set('from', e.target.value)} onBlur={() => form.blur('from')} />
            <Input label="To" type="date" value={form.values.to} error={form.errors.to} onChange={(e) => form.set('to', e.target.value)} onBlur={() => form.blur('to')} />
          </div>
          <Dropdown label="Format" value={form.values.format} options={FORMATS} onChange={(v) => form.set('format', v)} />
          <p className="text-12 text-muted">Notes are private and never included in reports. Maximum range: 366 days.</p>
          <Button type="submit" disabled={busy}>{busy ? 'Preparing…' : 'Download report'}</Button>
        </form>
      </Card>
    </>
  )
}
