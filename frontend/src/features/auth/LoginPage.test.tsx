import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { login, loginWithCode, resendLoginCode } from '../../api/auth'
import { ApiError } from '../../api/client'
import { fetchDashboardSummary } from '../../api/dashboard'
import type { TwoFactorChallenge } from '../../api/types'
import { renderApp, TEST_USERS } from '../../test/renderApp'
import { tokenStore } from './tokenStore'

vi.mock('../../api/auth', () => ({ login: vi.fn(), loginWithCode: vi.fn(), resendLoginCode: vi.fn(), fetchCurrentUser: vi.fn() }))
vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))

beforeEach(() => {
  vi.resetAllMocks()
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

const CHALLENGE: TwoFactorChallenge = { challenge: 'random-value', expiresIn: 600, resendIn: 60, resendsLeft: 3 }
const SESSION = { accessToken: 'jwt-token', tokenType: 'Bearer' as const, expiresIn: 900, user: { ...TEST_USERS.EMPLOYEE, twoFactorEnabled: true } }

describe('LoginPage with two-factor sign-in', () => {
  afterEach(() => vi.useRealTimers())

  const codeInput = () => screen.findByLabelText(/^code/i)

  async function openCodeStep(challenge = CHALLENGE, path = '/login') {
    vi.mocked(login).mockResolvedValue(challenge)
    const app = renderApp(path)
    await screen.findByRole('heading', { name: /sign in/i })
    await userEvent.type(emailInput(), 'employee@test.local')
    await userEvent.type(passwordInput(), 'correct-password')
    await submit()
    await screen.findByRole('heading', { name: 'Enter your code' })
    return app
  }

  it('asks for the code and opens the requested page when it is right', async () => {
    vi.mocked(loginWithCode).mockResolvedValue(SESSION)
    const { router } = await openCodeStep(CHALLENGE, '/projects')
    expect(screen.getByText('employee@test.local')).toBeInTheDocument()
    expect(tokenStore.get()).toBeNull()

    await userEvent.click(await codeInput())
    await userEvent.paste(' 048 291 ')
    await submit()

    expect(await screen.findByRole('heading', { level: 1, name: /^projects$/i })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/projects')
    expect(loginWithCode).toHaveBeenCalledWith('random-value', '048291')
    expect(tokenStore.get()).toBe('jwt-token')
  })

  it('does not send an incomplete code', async () => {
    await openCodeStep()
    await userEvent.type(await codeInput(), '12a34')
    await submit()
    expect(await codeInput()).toHaveValue('1234')
    expect(await codeInput()).toHaveAccessibleDescription('Enter the 6 digits from the email.')
    expect(loginWithCode).not.toHaveBeenCalled()
  })

  it('shows a wrong code at the field and lets the person try again', async () => {
    vi.mocked(loginWithCode).mockRejectedValue(new ApiError(400, 'WRONG_CODE', 'Not right.', { code: 'This code is not right.' }))
    await openCodeStep()
    await userEvent.type(await codeInput(), '111111')
    await submit()
    expect(await screen.findByText('This code is not right.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
  })

  it('goes back to the first step when no code helps any more', async () => {
    vi.mocked(loginWithCode).mockRejectedValue(new ApiError(400, 'CODE_EXPIRED', 'This code is not valid any more. Please sign in again.'))
    await openCodeStep()
    await userEvent.type(await codeInput(), '111111')
    await submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('Please sign in again.')
    expect(emailInput()).toHaveValue('employee@test.local')
    expect(passwordInput()).toHaveValue('')
  })

  it('sends another code after the wait, as often as allowed', async () => {
    vi.mocked(resendLoginCode).mockResolvedValue({ ...CHALLENGE, resendsLeft: 0 })
    await openCodeStep({ ...CHALLENGE, resendsLeft: 1 })
    expect(screen.getByRole('button', { name: /send another code in (60|59) s/i })).toBeDisabled()

    // The clock is what counts, not how often the timer ran.
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(Date.now() + 61_000)
    await userEvent.click(await screen.findByRole('button', { name: 'Send another code' }, { timeout: 3_000 }))

    expect(await screen.findByText('A new code was sent.')).toBeInTheDocument()
    expect(resendLoginCode).toHaveBeenCalledWith('random-value')
    expect(screen.queryByRole('button', { name: /send another code/i })).not.toBeInTheDocument()
  })

  it('can be left', async () => {
    await openCodeStep()
    await userEvent.click(screen.getByRole('button', { name: 'Back to sign-in' }))
    expect(passwordInput()).toHaveValue('')
  })

  it('says why no code can be sent', async () => {
    vi.mocked(login).mockRejectedValue(new ApiError(409, 'EMAIL_NOT_SET_UP', 'TaskFlow cannot send emails, because no mail server is set up.'))
    renderApp('/login')
    await userEvent.type(emailInput(), 'employee@test.local')
    await userEvent.type(passwordInput(), 'correct-password')
    await submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('no mail server is set up')
  })
})
