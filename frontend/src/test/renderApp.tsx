import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import type { Role, User } from '../api/types'
import type { AuthState } from '../features/auth/AuthContext'
import { AuthProvider } from '../features/auth/AuthProvider'
import { routes } from '../routes/routes'

export const TEST_USERS: Record<Role, User> = {
  ADMIN: { id: 1, fullName: 'Test Admin', email: 'admin@test.local', role: 'ADMIN' },
  PROJECT_MANAGER: { id: 2, fullName: 'Test Manager', email: 'pm@test.local', role: 'PROJECT_MANAGER' },
  EMPLOYEE: { id: 3, fullName: 'Test Employee', email: 'employee@test.local', role: 'EMPLOYEE' },
}

/** Renders the real route table at `path`, optionally signed in as `role`. */
export function renderApp(path: string, role?: Role) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const authState: AuthState = role ? { status: 'authenticated', user: TEST_USERS[role] } : { status: 'anonymous', user: null }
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
