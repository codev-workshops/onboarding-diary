import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import type { Role } from '../api/types'
import { useAuth } from './AuthContext'

export function ProtectedRoute({ roles, children }: { roles?: Role[]; children: ReactNode }) {
  const { user } = useAuth()
  const location = useLocation()

  if (!user) {
    const returnTo = encodeURIComponent(location.pathname + location.search)
    return <Navigate to={`/login?returnTo=${returnTo}`} replace />
  }
  if (roles && !roles.includes(user.role)) {
    return (
      <div className="rounded-box bg-card p-8 text-center shadow-float" role="alert">
        <h1 className="text-20 font-bold text-heading">You don't have access to this page</h1>
        <p className="mt-2 text-14 text-muted">This page is only available to {roles.join(' or ')} users.</p>
      </div>
    )
  }
  return <>{children}</>
}
