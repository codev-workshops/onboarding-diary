import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, ApiError, apiSend, query } from '../api/client'
import { ROLES, type User } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card, ErrorBanner, PageHeader } from '../components/Card'
import { Dropdown } from '../components/Dropdown'
import { Input } from '../components/Input'
import { Modal } from '../components/Modal'
import { useToast } from '../components/Toast'
import { rules, today, useForm } from '../components/useForm'

const NO_MANAGER = 'none'

function UserForm({ user, managers, onSaved, onCancel }: { user: User | null; managers: User[]; onSaved: () => void; onCancel: () => void }) {
  const { user: me } = useAuth()
  const toast = useToast()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const isSelf = user?.id === me?.id
  const form = useForm(
    {
      email: user?.email ?? '', password: '', fullName: user?.fullName ?? '', department: user?.department ?? '',
      startDate: user?.startDate ?? today(), role: user?.role ?? 'Recruit',
      managerId: user?.managerId ? String(user.managerId) : NO_MANAGER, isActive: String(user?.isActive ?? true),
    },
    {
      email: user ? undefined : rules.all(rules.required('an email address'), rules.email),
      password: user ? (v) => (v ? rules.password(v, {}) : undefined) : rules.password,
      fullName: rules.all(rules.required('a full name'), rules.max(100)),
      department: rules.all(rules.required('a department'), rules.max(100)),
      startDate: rules.required('a start date'),
    },
  )

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!form.validateAll()) return
    setBusy(true)
    const v = form.values
    const managerId = v.role === 'Recruit' && v.managerId !== NO_MANAGER ? Number(v.managerId) : null
    try {
      if (user)
        await apiSend('PUT', `/users/${user.id}`, {
          fullName: v.fullName, department: v.department, startDate: v.startDate, role: v.role, managerId,
          isActive: v.isActive === 'true', newPassword: v.password || null,
        })
      else
        await apiSend('POST', '/users', { email: v.email, password: v.password, fullName: v.fullName, department: v.department, startDate: v.startDate, role: v.role, managerId })
      toast(user ? 'User updated.' : 'User created.')
      onSaved()
    } catch (err) {
      if (err instanceof ApiError) {
        form.setServerErrors({ ...err.fieldErrors, ...(err.fieldErrors.newPassword ? { password: err.fieldErrors.newPassword } : {}) })
        setError(err.message)
      } else setError('Save failed.')
    } finally {
      setBusy(false)
    }
  }

  const text = (name: string, label: string, type = 'text', hint?: string) => (
    <Input label={label} type={type} hint={hint} value={form.values[name]} error={form.errors[name]} onChange={(e) => form.set(name, e.target.value)} onBlur={() => form.blur(name)} />
  )

  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-4">
      <ErrorBanner message={error} />
      {user ? <p className="text-14 text-muted">{user.email}</p> : text('email', 'Email', 'email')}
      {text('password', user ? 'New password' : 'Password', 'password', user ? 'Leave blank to keep the current password.' : 'At least 8 characters, including a letter and a digit.')}
      {text('fullName', 'Full name')}
      {text('department', 'Department')}
      {text('startDate', 'Start date', 'date')}
      <Dropdown label="Role" value={form.values.role} disabled={isSelf}
        options={ROLES.map((r) => ({ value: r, label: r }))} onChange={(v) => form.set('role', v)} />
      {form.values.role === 'Recruit' && (
        <Dropdown label="Manager" value={form.values.managerId} error={form.errors.managerId}
          options={[{ value: NO_MANAGER, label: 'No manager' }, ...managers.map((m) => ({ value: String(m.id), label: m.fullName, disabled: !m.isActive }))]}
          onChange={(v) => form.set('managerId', v)} />
      )}
      {user && (
        <Dropdown label="Status" value={form.values.isActive} disabled={isSelf}
          options={[{ value: 'true', label: 'Active' }, { value: 'false', label: 'Deactivated' }]} onChange={(v) => form.set('isActive', v)} />
      )}
      {isSelf && <p className="text-12 text-muted">You can't change your own role or deactivate yourself.</p>}
      <div className="mt-2 flex justify-end gap-2">
        <Button variant="tertiary" onClick={onCancel}>Cancel</Button>
        <Button type="submit" disabled={busy}>{busy ? 'Saving…' : user ? 'Save user' : 'Create user'}</Button>
      </div>
    </form>
  )
}

export function AdminUsersPage() {
  const [users, setUsers] = useState<User[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [search, setSearch] = useState('')
  const [role, setRole] = useState('')
  const [editing, setEditing] = useState<User | null | 'new'>(null)

  const load = useCallback(() => {
    api<User[]>(`/users${query({ search, role })}`)
      .then(setUsers)
      .catch((e) => setError(e instanceof ApiError ? e.message : 'Failed to load users.'))
  }, [search, role])

  useEffect(() => {
    const t = setTimeout(load, 250)
    return () => clearTimeout(t)
  }, [load])

  const [managers, setManagers] = useState<User[]>([])
  useEffect(() => {
    if (editing === null) return
    api<User[]>('/users?role=Manager').then(setManagers).catch(() => setManagers([]))
  }, [editing])

  return (
    <>
      <PageHeader title="Users" subtitle="Create users, change roles, assign managers and deactivate accounts."
        actions={<Button variant="primaryRounded" icon="+" onClick={() => setEditing('new')}>New user</Button>} />
      <Card className="mb-6">
        <div className="grid gap-4 sm:grid-cols-2">
          <Input label="Search" placeholder="Name or email" value={search} onChange={(e) => setSearch(e.target.value)} />
          <Dropdown label="Role" value={role} options={[{ value: '', label: 'All roles' }, ...ROLES.map((r) => ({ value: r, label: r }))]} onChange={setRole} />
        </div>
      </Card>
      <ErrorBanner message={error} />
      {users === null ? (
        <p className="text-14 text-muted">Loading…</p>
      ) : (
        <div className="overflow-x-auto rounded-box bg-card shadow-float">
          <table className="w-full text-left text-14">
            <thead>
              <tr className="border-b border-line">
                {['Name', 'Email', 'Role', 'Department', 'Manager', 'Status'].map((h) => (
                  <th key={h} scope="col" className="px-4 py-3 text-10 font-semibold tracking-wide text-muted uppercase">{h}</th>
                ))}
                <th scope="col" className="px-4 py-3"><span className="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              {users.map((u) => (
                <tr key={u.id} className="border-b border-line last:border-0 hover:bg-page">
                  <td className="px-4 py-3 font-semibold text-ink">{u.fullName}</td>
                  <td className="px-4 py-3 text-ink">{u.email}</td>
                  <td className="px-4 py-3"><Badge value={u.role} tone="soft" /></td>
                  <td className="px-4 py-3 text-ink">{u.department}</td>
                  <td className="px-4 py-3 text-ink">{u.role === 'Recruit' ? (u.managerName ?? '—') : ''}</td>
                  <td className="px-4 py-3"><Badge value={u.isActive ? 'Active' : 'Deactivated'} tone={u.isActive ? 'neutral' : 'alert'} /></td>
                  <td className="px-4 py-3 text-right"><Button variant="tertiary" size="sm" onClick={() => setEditing(u)} aria-label={`Edit ${u.fullName}`}>Edit</Button></td>
                </tr>
              ))}
            </tbody>
          </table>
          {users.length === 0 && <p className="p-6 text-14 text-muted">No users match.</p>}
        </div>
      )}
      <Modal title={editing === 'new' ? 'New user' : 'Edit user'} open={editing !== null} onClose={() => setEditing(null)}>
        {editing !== null && (
          <UserForm user={editing === 'new' ? null : editing} managers={managers} onCancel={() => setEditing(null)} onSaved={() => { setEditing(null); load() }} />
        )}
      </Modal>
    </>
  )
}
