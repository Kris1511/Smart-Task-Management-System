import { createContext, useContext } from 'react'
import type { Role, User } from '../../api/types'

/**
 * `loading` only exists at start-up while the app tries to restore the session
 * from the refresh cookie; it then becomes `authenticated` or `anonymous`.
 */
export type AuthState =
  | { status: 'loading'; user: null }
  | { status: 'anonymous'; user: null }
  | { status: 'authenticated'; user: User }

export interface AuthContextValue {
  state: AuthState
  login: (email: string, password: string) => Promise<void>
  /** Ends the session on the server, then clears local state. Never rejects. */
  logout: () => Promise<void>
  hasRole: (...roles: Role[]) => boolean
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
