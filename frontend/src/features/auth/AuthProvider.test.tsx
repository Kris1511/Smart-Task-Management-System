import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { refreshSession } from '../../api/auth'
import { ApiError } from '../../api/client'
import { fetchDashboardSummary } from '../../api/dashboard'
import { renderApp, TEST_USERS } from '../../test/renderApp'
import { tokenStore } from './tokenStore'

vi.mock('../../api/auth', () => ({ login: vi.fn(), logout: vi.fn(), refreshSession: vi.fn() }))
vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))

beforeEach(() => {
  vi.clearAllMocks()
  tokenStore.set(null)
  vi.mocked(fetchDashboardSummary).mockReturnValue(new Promise(() => {}))
})

describe('session restore on page load', () => {
  it('shows a loading state, then the requested page when the refresh cookie is valid', async () => {
    let resolve!: (value: Awaited<ReturnType<typeof refreshSession>>) => void
    vi.mocked(refreshSession).mockReturnValue(new Promise((r) => (resolve = r)))

    const { router } = renderApp('/help', 'restoring')

    expect(screen.getByText(/restoring your session/i)).toBeInTheDocument()
    resolve({ accessToken: 'new-token', tokenType: 'Bearer', expiresIn: 900, user: TEST_USERS.EMPLOYEE })
    expect(await screen.findByRole('heading', { level: 1, name: /help & support/i })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/help')
    expect(refreshSession).toHaveBeenCalledOnce()
  })

  it('goes to the login page, remembering the target, when there is no valid session', async () => {
    vi.mocked(refreshSession).mockRejectedValue(new ApiError(401, 'UNAUTHORIZED', 'Your session has expired.'))

    const { router } = renderApp('/projects', 'restoring')

    expect(await screen.findByRole('heading', { name: /sign in to your account/i })).toBeInTheDocument()
    expect(router.state.location.state).toEqual({ from: '/projects' })
    // A missing session on load is normal: no error message is shown.
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('offers to try again, instead of the login page, when the server cannot answer', async () => {
    vi.mocked(refreshSession)
      .mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', 'The service is temporarily unavailable.'))
      .mockResolvedValueOnce({ accessToken: 'new-token', tokenType: 'Bearer', expiresIn: 900, user: TEST_USERS.EMPLOYEE })

    const { router } = renderApp('/help', 'restoring')

    expect(await screen.findByRole('alert')).toHaveTextContent(/couldn't restore your session.*temporarily unavailable/i)
    expect(router.state.location.pathname).toBe('/help')

    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('heading', { level: 1, name: /help & support/i })).toBeInTheDocument()
  })

  it('does not try to restore when the user opens the login page while signed out', async () => {
    renderApp('/login')
    expect(await screen.findByRole('heading', { name: /sign in to your account/i })).toBeInTheDocument()
    expect(refreshSession).not.toHaveBeenCalled()
  })
})
