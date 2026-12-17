import { useState } from 'react'
import { NavLink, Outlet } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { Badge } from './Badge'
import { Button } from './Button'
import { Dropdown } from './Dropdown'
import { useViewing } from './Viewing'

const NAV = [
  { to: '/', label: 'Dashboard' },
  { to: '/tasks', label: 'Tasks' },
  { to: '/issues', label: 'Issues' },
  { to: '/feedback', label: 'Feedback' },
  { to: '/notes', label: 'Notes' },
  { to: '/reports', label: 'Reports' },
]

export function RecruitPicker() {
  const { recruits, recruitId, setRecruitId, readOnly, loading } = useViewing()
  if (!readOnly) return null
  if (!loading && recruits.length === 0) return <span className="text-14 text-muted">No recruits assigned</span>
  return (
    <div className="w-60">
      <Dropdown
        label="Viewing recruit"
        hideLabel
        value={recruitId === null ? null : String(recruitId)}
        options={recruits.map((r) => ({ value: String(r.id), label: r.fullName }))}
        onChange={(v) => setRecruitId(Number(v))}
        placeholder={loading ? 'Loading recruits…' : 'Select a recruit'}
      />
    </div>
  )
}

export function Layout() {
  const { user, logout, hasRole } = useAuth()
  const [menuOpen, setMenuOpen] = useState(false)
  const links = hasRole('Admin') ? [...NAV, { to: '/admin/users', label: 'Users' }] : NAV

  return (
    <div className="min-h-screen md:flex">
      <aside className={`bg-brand text-on-brand md:block md:w-56 md:shrink-0 ${menuOpen ? 'block' : 'hidden'}`}>
        <div className="hidden px-6 py-6 text-16 font-bold md:block">Onboarding Diary</div>
        <nav aria-label="Main" className="flex flex-col gap-1 px-3 pb-4 md:pb-0">
          {links.map((l) => (
            <NavLink
              key={l.to}
              to={l.to}
              end={l.to === '/'}
              onClick={() => setMenuOpen(false)}
              className={({ isActive }) =>
                `focus-ring rounded-box px-4 py-2 text-14 transition-colors ${isActive ? 'bg-card font-semibold text-link' : 'text-on-brand hover:bg-brand-hover'}`
              }
            >
              {l.label}
            </NavLink>
          ))}
        </nav>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex flex-wrap items-center gap-4 border-b border-line bg-card px-4 py-3 md:px-8">
          <button
            type="button"
            className="focus-ring rounded-box border border-line px-3 py-2 text-14 text-muted md:hidden"
            aria-expanded={menuOpen}
            aria-label="Toggle menu"
            onClick={() => setMenuOpen((o) => !o)}
          >
            ☰
          </button>
          <span className="text-16 font-bold text-heading md:hidden">Onboarding Diary</span>
          <RecruitPicker />
          <div className="ml-auto flex items-center gap-3">
            <span className="hidden text-14 font-semibold text-heading sm:inline">{user?.fullName}</span>
            {user && <Badge value={user.role} tone="soft" />}
            <NavLink to="/profile" className="focus-ring rounded-box text-14 text-link hover:underline">
              Profile
            </NavLink>
            <Button variant="tertiary" size="sm" onClick={logout}>
              Log out
            </Button>
          </div>
        </header>
        <main className="flex-1 p-4 md:p-8">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
