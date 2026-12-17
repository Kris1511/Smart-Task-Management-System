import { Navigate, Outlet, useLocation } from 'react-router'
import type { Role } from '../api/types'
import { useAuth } from '../features/auth/AuthContext'
import { ForbiddenPage } from './ErrorPages'

/** Requires a signed-in user; otherwise redirects to /login and remembers the target. */
export function RequireAuth() {
  const { state } = useAuth()
  const location = useLocation()

  if (state.status !== 'authenticated') {
    return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
  }
  return <Outlet />
}

/**
 * Hides a route from roles that cannot use it. This is a UX convenience only:
 * the backend independently rejects the same requests with 403.
 */
export function RequireRole({ roles }: { roles: Role[] }) {
  const { hasRole } = useAuth()
  return hasRole(...roles) ? <Outlet /> : <ForbiddenPage />
}
