import { Navigate, Outlet, useLocation } from 'react-router'
import type { Role } from '../api/types'
import { ErrorState, LoadingState } from '../components/ui/States'
import { useAuth } from '../features/auth/AuthContext'
import { ForbiddenPage } from './ErrorPages'

/** Requires a signed-in user; otherwise redirects to /login and remembers the target. */
export function RequireAuth() {
  const { state, restoreSession } = useAuth()
  const location = useLocation()

  if (state.status === 'loading') return <SessionRestoring />
  if (state.status === 'unavailable') {
    // Not the login page: the session may well be valid, the server just cannot confirm it right now.
    return (
      <ErrorState title="Couldn't restore your session" message={state.message} onRetry={restoreSession} className="min-h-full" />
    )
  }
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

/** Shown for the brief moment the app restores a session from the refresh cookie. */
export function SessionRestoring() {
  return <LoadingState label="Restoring your session…" className="min-h-full" />
}
