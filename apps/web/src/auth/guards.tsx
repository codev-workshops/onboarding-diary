import type { Role } from '@onboarding-diary/shared';
import { Navigate, Outlet, useLocation, useSearchParams } from 'react-router-dom';
import { FullPageSpinner } from '../components/ui/Spinner';
import { safeNextPath } from '../lib/redirect';
import { useAuth } from './auth-context';

/** Signed-in routes. Anonymous visitors go to `/login?next=<here>` and come back after login. */
export function RequireAuth() {
  const { state } = useAuth();
  const location = useLocation();

  if (state.status === 'loading') return <FullPageSpinner />;
  if (state.status === 'anonymous') {
    const here = `${location.pathname}${location.search}`;
    const keepNext = !state.loggedOut && location.pathname !== '/';
    return (
      <Navigate to={keepNext ? `/login?next=${encodeURIComponent(here)}` : '/login'} replace />
    );
  }
  return <Outlet />;
}

export function RequireRole({ roles }: { roles: Role[] }) {
  const { state } = useAuth();
  if (state.status !== 'authenticated' || !roles.includes(state.user.role)) {
    return <Navigate to="/403" replace />;
  }
  return <Outlet />;
}

/** `/login` and `/signup`: signed-in users are sent on to `?next=` or the dashboard. */
export function PublicOnly() {
  const { state } = useAuth();
  const [params] = useSearchParams();

  if (state.status === 'loading') return <FullPageSpinner />;
  if (state.status === 'authenticated') {
    return <Navigate to={safeNextPath(params.get('next'))} replace />;
  }
  return <Outlet />;
}
