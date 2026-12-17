import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { login as loginRequest } from '../../api/auth'
import { setUnauthorizedHandler } from '../../api/client'
import type { Role } from '../../api/types'
import { AuthContext, type AuthContextValue, type AuthState } from './AuthContext'
import { tokenStore } from './tokenStore'

const ANONYMOUS: AuthState = { status: 'anonymous', user: null }

/**
 * Client-side session state. This only decides what to *show*;
 * every permission is enforced again by the backend.
 */
export function AuthProvider({ children, initialState = ANONYMOUS }: { children: ReactNode; initialState?: AuthState }) {
  const [state, setState] = useState<AuthState>(initialState)
  const queryClient = useQueryClient()

  const logout = useCallback(() => {
    tokenStore.set(null)
    queryClient.clear()
    setState(ANONYMOUS)
  }, [queryClient])

  const login = useCallback(async (email: string, password: string) => {
    const response = await loginRequest({ email, password })
    tokenStore.set(response.accessToken)
    setState({ status: 'authenticated', user: response.user })
  }, [])

  useEffect(() => {
    setUnauthorizedHandler(logout)
    return () => setUnauthorizedHandler(null)
  }, [logout])

  const value = useMemo<AuthContextValue>(
    () => ({
      state,
      login,
      logout,
      hasRole: (...roles: Role[]) => state.status === 'authenticated' && roles.includes(state.user.role),
    }),
    [state, login, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
