import { createContext, useContext } from 'react'
import type { LoginResponse, Role, TwoFactorChallenge, User } from '../../api/types'

/**
 * `loading` only exists at start-up while the app tries to restore the session
 * from the refresh cookie; it then becomes `authenticated` or `anonymous`, or `unavailable`
 * when the server could not answer, so it is not known whether the session is still valid.
 */
export type AuthState =
  | { status: 'loading'; user: null }
  | { status: 'anonymous'; user: null }
  | { status: 'unavailable'; user: null; message: string }
  | { status: 'authenticated'; user: User }

export interface AuthContextValue {
  state: AuthState
  /** Null if the person is signed in now; otherwise a code is needed first, see `applySession`. */
  login: (email: string, password: string) => Promise<TwoFactorChallenge | null>
  /** Ends the session on the server, then clears local state. Never rejects. */
  logout: () => Promise<void>
  /** Tries again to restore the session after `unavailable`. */
  restoreSession: () => void
  hasRole: (...roles: Role[]) => boolean
  /** After the user edits their own profile. */
  updateUser: (user: User) => void
  /** After the server issued a new session for this browser (after a code or a password change). */
  applySession: (session: LoginResponse) => void
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
