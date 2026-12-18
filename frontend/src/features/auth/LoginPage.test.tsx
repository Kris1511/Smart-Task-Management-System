import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { login } from '../../api/auth'
import { ApiError } from '../../api/client'
import { fetchDashboardSummary } from '../../api/dashboard'
import { renderApp, TEST_USERS } from '../../test/renderApp'
import { tokenStore } from './tokenStore'

vi.mock('../../api/auth', () => ({ login: vi.fn(), fetchCurrentUser: vi.fn() }))
vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))

beforeEach(() => {
  vi.mocked(login).mockReset()
  vi.mocked(fetchDashboardSummary).mockReturnValue(new Promise(() => {}))
  tokenStore.set(null)
})

const emailInput = () => screen.getByLabelText(/^email/i)
const passwordInput = () => screen.getByLabelText(/^password/i)
const submit = () => userEvent.click(screen.getByRole('button', { name: /sign in/i }))

describe('LoginPage', () => {
  it('shows field errors and does not call the API when the form is empty', async () => {
    renderApp('/login')
    await submit()
    expect(screen.getByText('Email is required.')).toBeInTheDocument()
    expect(screen.getByText('Password is required.')).toBeInTheDocument()
    expect(emailInput()).toHaveAttribute('aria-invalid', 'true')
    expect(login).not.toHaveBeenCalled()
  })

  it('rejects a malformed email', async () => {
    renderApp('/login')
    await userEvent.type(emailInput(), 'not-an-email')
    await userEvent.type(passwordInput(), 'secret')
    await submit()
    expect(screen.getByText('Enter a valid email address.')).toBeInTheDocument()
    expect(login).not.toHaveBeenCalled()
  })

  it('shows a generic message for wrong credentials', async () => {
    vi.mocked(login).mockRejectedValue(new ApiError(401, 'UNAUTHORIZED', 'Bad credentials for user x'))
    renderApp('/login')
    await userEvent.type(emailInput(), 'someone@test.local')
    await userEvent.type(passwordInput(), 'wrong')
    await submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password.')
    expect(tokenStore.get()).toBeNull()
  })

  it('shows the server message for network failures', async () => {
    vi.mocked(login).mockRejectedValue(new ApiError(0, 'NETWORK_ERROR', 'Unable to reach the server.'))
    renderApp('/login')
    await userEvent.type(emailInput(), 'someone@test.local')
    await userEvent.type(passwordInput(), 'pw')
    await submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('Unable to reach the server.')
  })

  it('signs in, stores the token in memory and opens the originally requested page', async () => {
    vi.mocked(login).mockResolvedValue({
      accessToken: 'jwt-token',
      tokenType: 'Bearer',
      expiresIn: 900,
      user: TEST_USERS.EMPLOYEE,
    })
    const { router } = renderApp('/projects')
    await screen.findByRole('heading', { name: /sign in/i })

    await userEvent.type(emailInput(), '  Employee@test.local ')
    await userEvent.type(passwordInput(), 'correct-password')
    await submit()

    expect(await screen.findByRole('heading', { level: 1, name: /^projects$/i })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/projects')
    expect(login).toHaveBeenCalledWith({ email: 'Employee@test.local', password: 'correct-password' })
    expect(tokenStore.get()).toBe('jwt-token')
    expect(screen.getByText(/welcome back, test!/i)).toBeInTheDocument()
  })
})
