import { useCallback, useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { api, ApiError, apiSend, query } from '../api/client'
import { label } from '../api/types'
import { Button } from '../components/Button'
import { Card, ErrorBanner, PageHeader } from '../components/Card'
import { Dropdown } from '../components/Dropdown'
import { Input, TextArea } from '../components/Input'
import { Modal } from '../components/Modal'
import { useToast } from '../components/Toast'
import { rules, useForm, type Validator, type Values } from '../components/useForm'
import { useViewing } from '../components/Viewing'

export interface FieldDef {
  name: string
  label: string
  kind: 'date' | 'text' | 'textarea' | 'select' | 'tags'
  options?: readonly string[]
  /** Display labels for options; defaults to the split enum name. */
  labels?: Record<string, string>
  required?: boolean
  max?: number
  hint?: string
  /** Hide the field (and skip its validation) unless this returns true. */
  visible?: (values: Values) => boolean
  validate?: Validator
}

export interface Column<T> {
  header: string
  render: (entry: T) => ReactNode
  className?: string
}

export interface EntryConfig<T extends { id: number }> {
  resource: string
  title: string
  singular: string
  fields: FieldDef[]
  /** Enum filters (query param name -> options); date range is always available. */
  filters: { name: string; label: string; options: readonly string[]; labels?: Record<string, string> }[]
  /** Extra query params derived from the active filters. */
  extraQuery?: (filters: Values) => Record<string, string | null>
  tagFilter?: boolean
  columns?: Column<T>[]
  card?: (entry: T) => { title: string; meta: ReactNode; body: string; footer?: ReactNode }
  toValues: (entry: T) => Values
  emptyValues: () => Values
}

export function NoRecruitSelected() {
  return (
    <Card>
      <p className="text-14 text-muted">Select a recruit in the header to see their diary.</p>
    </Card>
  )
}

function validatorFor(f: FieldDef): Validator {
  const checks: Validator[] = []
  if (f.required) checks.push(rules.required(f.label.toLowerCase()))
  if (f.max) checks.push(rules.max(f.max))
  if (f.validate) checks.push(f.validate)
  return rules.all(...checks)
}

function toPayload(fields: FieldDef[], values: Values, saved: Values | null) {
  const payload: Record<string, unknown> = {}
  for (const f of fields) {
    const hidden = f.visible && !f.visible(values)
    const v = (hidden ? saved?.[f.name] : values[f.name]) ?? ''
    if (f.kind === 'tags') payload[f.name] = v.split(',').map((t) => t.trim()).filter(Boolean)
    else payload[f.name] = v.trim() === '' ? null : v
  }
  return payload
}

function EntryForm<T extends { id: number }>({ config, entry, onSaved, onCancel }: { config: EntryConfig<T>; entry: T | null; onSaved: () => void; onCancel: () => void }) {
  const toast = useToast()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const form = useForm(entry ? config.toValues(entry) : config.emptyValues(), Object.fromEntries(config.fields.map((f) => [f.name, validatorFor(f)])))
  const shown = config.fields.filter((f) => !f.visible || f.visible(form.values))

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!form.validateAll(shown.map((f) => f.name))) return
    setBusy(true)
    try {
      const body = toPayload(config.fields, form.values, entry ? config.toValues(entry) : null)
      if (entry) await apiSend('PUT', `/${config.resource}/${entry.id}`, body)
      else await apiSend('POST', `/${config.resource}`, body)
      toast(`${config.singular} ${entry ? 'updated' : 'added'}.`)
      onSaved()
    } catch (err) {
      if (err instanceof ApiError) {
        form.setServerErrors(err.fieldErrors)
        setError(err.message)
      } else setError('Save failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-4">
      <ErrorBanner message={error} />
      {shown.map((f) => {
        const common = { label: f.label, error: form.errors[f.name], hint: f.hint }
        if (f.kind === 'select')
          return (
            <Dropdown key={f.name} label={f.label} error={form.errors[f.name]} value={form.values[f.name] || null}
              options={f.options!.map((o) => ({ value: o, label: f.labels?.[o] ?? label(o) }))}
              onChange={(v) => { form.set(f.name, v) }} />
          )
        if (f.kind === 'textarea')
          return <TextArea key={f.name} {...common} value={form.values[f.name]} onChange={(e) => form.set(f.name, e.target.value)} onBlur={() => form.blur(f.name)} />
        return (
          <Input key={f.name} {...common} type={f.kind === 'date' ? 'date' : 'text'} value={form.values[f.name]}
            onChange={(e) => form.set(f.name, e.target.value)} onBlur={() => form.blur(f.name)} />
        )
      })}
      <div className="mt-2 flex justify-end gap-2">
        <Button variant="tertiary" onClick={onCancel}>Cancel</Button>
        <Button type="submit" disabled={busy}>{busy ? 'Saving…' : `Save ${config.singular.toLowerCase()}`}</Button>
      </div>
    </form>
  )
}

/** List + filters + create/edit/delete for one diary entry type. Read-only for Managers/Admins. */
export function EntryPage<T extends { id: number }>({ config }: { config: EntryConfig<T> }) {
  const { recruitId, readOnly, recruits } = useViewing()
  const toast = useToast()
  const [items, setItems] = useState<T[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [filters, setFilters] = useState<Values>({})
  const [editing, setEditing] = useState<T | null | 'new'>(null)
  const [deleting, setDeleting] = useState<T | null>(null)

  const load = useCallback(() => {
    if (recruitId === null) return
    api<T[]>(`/${config.resource}${query({ ...filters, ...config.extraQuery?.(filters), recruitId: readOnly ? recruitId : null })}`)
      .then((list) => {
        setItems(list)
        setError(null)
      })
      .catch((e) => {
        setItems([])
        setError(e instanceof ApiError ? (Object.values(e.fieldErrors)[0] ?? e.message) : 'Failed to load.')
      })
  }, [config, filters, recruitId, readOnly])

  useEffect(load, [load])

  if (recruitId === null) return <NoRecruitSelected />

  const setFilter = (name: string, value: string) => setFilters((f) => ({ ...f, [name]: value }))
  const viewing = readOnly ? recruits.find((r) => r.id === recruitId)?.fullName : null

  const confirmDelete = async () => {
    if (!deleting) return
    try {
      await apiSend('DELETE', `/${config.resource}/${deleting.id}`)
      toast(`${config.singular} deleted.`)
      load()
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Delete failed.', 'error')
    }
    setDeleting(null)
  }

  const rowActions = (entry: T) =>
    !readOnly && (
      <span className="flex justify-end gap-2">
        <Button variant="tertiary" size="sm" onClick={() => setEditing(entry)} aria-label={`Edit ${config.singular.toLowerCase()}`}>Edit</Button>
        <Button variant="tertiary" size="sm" onClick={() => setDeleting(entry)} aria-label={`Delete ${config.singular.toLowerCase()}`}>Delete</Button>
      </span>
    )

  return (
    <>
      <PageHeader
        title={config.title}
        subtitle={viewing ? `Viewing ${viewing}'s diary (read-only)` : undefined}
        actions={!readOnly && <Button variant="primaryRounded" icon="+" onClick={() => setEditing('new')}>New {config.singular.toLowerCase()}</Button>}
      />

      <Card className="mb-6">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Input label="From" type="date" value={filters.from ?? ''} onChange={(e) => setFilter('from', e.target.value)} />
          <Input label="To" type="date" value={filters.to ?? ''} onChange={(e) => setFilter('to', e.target.value)} />
          {config.filters.map((f) => (
            <Dropdown key={f.name} label={f.label} value={filters[f.name] ?? ''}
              options={[{ value: '', label: 'All' }, ...f.options.map((o) => ({ value: o, label: f.labels?.[o] ?? label(o) }))]}
              onChange={(v) => setFilter(f.name, v)} />
          ))}
          {config.tagFilter && <Input label="Tag" placeholder="e.g. git" value={filters.tag ?? ''} onChange={(e) => setFilter('tag', e.target.value)} />}
        </div>
      </Card>

      <ErrorBanner message={error} />

      {items === null ? (
        <p className="text-14 text-muted">Loading…</p>
      ) : items.length === 0 ? (
        <Card>
          <p className="text-14 text-muted">
            {Object.values(filters).some(Boolean) ? 'No entries match these filters.' : readOnly ? 'No entries yet.' : `No ${config.title.toLowerCase()} yet — add your first one.`}
          </p>
        </Card>
      ) : config.columns ? (
        <div className="overflow-x-auto rounded-box bg-card shadow-float">
          <table className="w-full text-left text-14">
            <thead>
              <tr className="border-b border-line">
                {config.columns.map((c) => (
                  <th key={c.header} scope="col" className={`px-4 py-3 text-10 font-semibold tracking-wide text-muted uppercase ${c.className ?? ''}`}>{c.header}</th>
                ))}
                {!readOnly && <th scope="col" className="px-4 py-3"><span className="sr-only">Actions</span></th>}
              </tr>
            </thead>
            <tbody>
              {items.map((entry) => (
                <tr key={entry.id} className="border-b border-line last:border-0 hover:bg-page">
                  {config.columns!.map((c) => (
                    <td key={c.header} className={`px-4 py-3 align-top text-ink ${c.className ?? ''}`}>{c.render(entry)}</td>
                  ))}
                  {!readOnly && <td className="px-4 py-3">{rowActions(entry)}</td>}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {items.map((entry) => {
            const c = config.card!(entry)
            return (
              <article key={entry.id} className="flex flex-col gap-2 rounded-box bg-card p-6 shadow-float">
                <div className="flex items-start justify-between gap-2">
                  <h3 className="text-16 font-bold text-heading">{c.title}</h3>
                  {c.meta}
                </div>
                <p className="text-14 break-words whitespace-pre-line text-ink">{c.body}</p>
                {c.footer}
                <div className="mt-auto pt-2">{rowActions(entry)}</div>
              </article>
            )
          })}
        </div>
      )}

      <Modal title={editing === 'new' ? `New ${config.singular.toLowerCase()}` : `Edit ${config.singular.toLowerCase()}`} open={editing !== null} onClose={() => setEditing(null)}>
        {editing !== null && (
          <EntryForm config={config} entry={editing === 'new' ? null : editing} onCancel={() => setEditing(null)}
            onSaved={() => { setEditing(null); load() }} />
        )}
      </Modal>

      <Modal title={`Delete ${config.singular.toLowerCase()}?`} open={deleting !== null} onClose={() => setDeleting(null)}>
        <p className="text-14 text-ink">This permanently deletes this {config.singular.toLowerCase()}. This can't be undone.</p>
        <div className="mt-6 flex justify-end gap-2">
          <Button variant="tertiary" onClick={() => setDeleting(null)}>Cancel</Button>
          <Button variant="quaternary" onClick={confirmDelete}>Delete</Button>
        </div>
      </Modal>
    </>
  )
}
