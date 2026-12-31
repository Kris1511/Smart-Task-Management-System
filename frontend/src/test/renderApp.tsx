import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import type { Role, User } from '../api/types'
import type { AuthState } from '../features/auth/AuthContext'
import { AuthProvider } from '../features/auth/AuthProvider'
import { routes } from '../routes/routes'

const CREATED = '2026-01-05T09:00:00Z'

export function testUser(id: number, fullName: string, email: string, role: Role, overrides: Partial<User> = {}): User {
  return { id, fullName, email, role, jobTitle: null, active: true, twoFactorEnabled: false, createdAt: CREATED, updatedAt: CREATED, ...overrides }
}

export const TEST_USERS: Record<Role, User> = {
  ADMIN: testUser(1, 'Test Admin', 'admin@test.local', 'ADMIN'),
  PROJECT_MANAGER: testUser(2, 'Test Manager', 'pm@test.local', 'PROJECT_MANAGER'),
  EMPLOYEE: testUser(3, 'Test Employee', 'employee@test.local', 'EMPLOYEE'),
}

/**
 * Renders the real route table at `path`, signed in as `role` (or anonymous).
 * Pass `'restoring'` to start in the loading state that restores a session from the refresh cookie.
 */
export function renderApp(path: string, role?: Role | 'restoring') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const authState: AuthState =
    role === 'restoring'
      ? { status: 'loading', user: null }
      : role
        ? { status: 'authenticated', user: TEST_USERS[role] }
        : { status: 'anonymous', user: null }
  const router = createMemoryRouter(routes, { initialEntries: [path] })

  const utils = render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider initialState={authState}>
        <RouterProvider router={router} />
      </AuthProvider>
    </QueryClientProvider>,
  )
  return { ...utils, router, queryClient }
}
