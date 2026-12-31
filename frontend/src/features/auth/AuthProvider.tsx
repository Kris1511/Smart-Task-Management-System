import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { login as loginRequest, logout as logoutRequest, refreshSession } from '../../api/auth'
import { isTemporaryFailure, setSessionHandlers } from '../../api/client'
import type { LoginResponse, Role, User } from '../../api/types'
import { AuthContext, type AuthContextValue, type AuthState } from './AuthContext'
import { tokenStore } from './tokenStore'

const ANONYMOUS: AuthState = { status: 'anonymous', user: null }
const LOADING: AuthState = { status: 'loading', user: null }

/**
 * Client-side session state. This only decides what to *show*;
 * every permission is enforced again by the backend.
 *
 * On start-up (`loading`) it restores the session from the HttpOnly refresh cookie,
 * so a page reload does not sign the user out even though the access token lives in memory.
 */
export function AuthProvider({ children, initialState = LOADING }: { children: ReactNode; initialState?: AuthState }) {
  const [state, setState] = useState<AuthState>(initialState)
  const queryClient = useQueryClient()

  /** Local sign-out: forget the token and every cached response of the previous user. */
  const clearSession = useCallback(() => {
    tokenStore.set(null)
    queryClient.clear()
    setState(ANONYMOUS)
  }, [queryClient])

  const logout = useCallback(async () => {
    try {
      await logoutRequest()
    } catch {
      // The server session expires on its own; still sign out locally.
    }
    clearSession()
  }, [clearSession])

  const applySession = useCallback((session: LoginResponse) => {
    tokenStore.set(session.accessToken)
    setState({ status: 'authenticated', user: session.user })
  }, [])

  const login = useCallback(
    async (email: string, password: string) => {
      const answer = await loginRequest({ email, password })
      if ('challenge' in answer) return answer
      applySession(answer)
      return null
    },
    [applySession],
  )

  const updateUser = useCallback(
    (user: User) => setState((current) => (current.status === 'authenticated' ? { status: 'authenticated', user } : current)),
    [],
  )

  useEffect(() => {
    setSessionHandlers({
      onRefreshed: (session) => setState({ status: 'authenticated', user: session.user }),
      onExpired: clearSession,
    })
    return () => setSessionHandlers(null)
  }, [clearSession])

  const restoreSession = useCallback(() => setState(LOADING), [])

  const restoring = state.status === 'loading'
  useEffect(() => {
    if (!restoring) return
    let cancelled = false
    refreshSession()
      .then((session) => {
        if (!cancelled) setState({ status: 'authenticated', user: session.user })
      })
      .catch((error: unknown) => {
        if (cancelled) return
        setState(isTemporaryFailure(error) ? { status: 'unavailable', user: null, message: error.message } : ANONYMOUS)
      })
    return () => {
      cancelled = true
    }
  }, [restoring])

  const value = useMemo<AuthContextValue>(
    () => ({
      state,
      login,
      logout,
      restoreSession,
      hasRole: (...roles: Role[]) => state.status === 'authenticated' && roles.includes(state.user.role),
      updateUser,
      applySession,
    }),
    [state, login, logout, restoreSession, updateUser, applySession],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
