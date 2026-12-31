import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { choosePassword, logout, requestPasswordReset } from '../../api/auth'
import { ApiError } from '../../api/client'
import { renderApp } from '../../test/renderApp'
import { tokenStore } from './tokenStore'

vi.mock('../../api/auth', () => ({
  login: vi.fn(),
  logout: vi.fn(),
  requestPasswordReset: vi.fn(),
  choosePassword: vi.fn(),
}))

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(logout).mockResolvedValue()
  tokenStore.set(null)
})

describe('ForgotPasswordPage', () => {
  const send = () => userEvent.click(screen.getByRole('button', { name: 'Send the link' }))

  it('is reached from the sign-in page and does not tell whether there is an account', async () => {
    vi.mocked(requestPasswordReset).mockResolvedValue()
    renderApp('/login')
    await userEvent.click(screen.getByRole('link', { name: 'Forgot your password?' }))

    await userEvent.type(screen.getByLabelText(/^email/i), ' nobody@test.local ')
    await send()

    expect(await screen.findByRole('heading', { name: 'Check your email' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('If nobody@test.local belongs to an account')
    expect(requestPasswordReset).toHaveBeenCalledWith('nobody@test.local')
  })

  it('checks the address first', async () => {
    renderApp('/forgot-password')
    await send()
    expect(screen.getByText('Email is required.')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText(/^email/i), 'nobody')
    await send()
    expect(screen.getByText('Enter a valid email address.')).toBeInTheDocument()
    expect(requestPasswordReset).not.toHaveBeenCalled()
  })

  it('names the way out when there is no mail server', async () => {
    vi.mocked(requestPasswordReset).mockRejectedValue(new ApiError(409, 'EMAIL_NOT_SET_UP', 'No mail server.'))
    renderApp('/forgot-password')
    await userEvent.type(screen.getByLabelText(/^email/i), 'anna@test.local')
    await send()
    expect(await screen.findByRole('alert')).toHaveTextContent('ask your administrator to set a new password for you')
  })

  it('shows that there were too many requests', async () => {
    vi.mocked(requestPasswordReset).mockRejectedValue(new ApiError(429, 'TOO_MANY_REQUESTS', 'A link was requested several times already.'))
    renderApp('/forgot-password')
    await userEvent.type(screen.getByLabelText(/^email/i), 'anna@test.local')
    await send()
    expect(await screen.findByRole('alert')).toHaveTextContent('several times already')
  })
})

describe('ResetPasswordPage', () => {
  const fill = async (password: string, confirm = password) => {
    await userEvent.type(screen.getByLabelText(/^new password/i), password)
    await userEvent.type(screen.getByLabelText(/^confirm new password/i), confirm)
    await userEvent.click(screen.getByRole('button', { name: 'Set the new password' }))
  }

  it('takes the token out of the address, sets the password and leads to the sign-in page', async () => {
    vi.mocked(choosePassword).mockResolvedValue()
    const { router } = renderApp('/reset-password#token=secret_Token-1')
    await screen.findByRole('heading', { name: 'Choose a new password' })
    await waitFor(() => expect(router.state.location.hash).toBe(''))

    await fill('Brand-New-Pass-7')

    expect(await screen.findByRole('status')).toHaveTextContent('Your new password is set.')
    expect(router.state.location.pathname).toBe('/login')
    expect(choosePassword).toHaveBeenCalledWith('secret_Token-1', 'Brand-New-Pass-7')
  })

  it('signs out whoever was signed in in this browser', async () => {
    vi.mocked(choosePassword).mockResolvedValue()
    tokenStore.set('old-token')
    const { router } = renderApp('/reset-password#token=t', 'EMPLOYEE')
    await fill('Brand-New-Pass-7')
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
    expect(logout).toHaveBeenCalled()
    expect(tokenStore.get()).toBeNull()
  })

  it('checks the password first', async () => {
    renderApp('/reset-password#token=t')
    await fill('lettersonly', 'something-else-1')
    expect(screen.getByText('Password must mix letters with numbers or symbols.')).toBeInTheDocument()
    expect(screen.getByText('Passwords do not match.')).toBeInTheDocument()
    expect(choosePassword).not.toHaveBeenCalled()
  })

  it('shows what the server does not accept', async () => {
    vi.mocked(choosePassword).mockRejectedValueOnce(new ApiError(400, 'BAD_REQUEST', 'Too common.', { password: 'Too common.' }))
    vi.mocked(choosePassword).mockRejectedValueOnce(new ApiError(0, 'NETWORK_ERROR', 'Unable to reach the server.'))
    renderApp('/reset-password#token=t')
    await fill('Brand-New-Pass-7')
    await waitFor(() => expect(screen.getByLabelText(/^new password/i)).toHaveAccessibleDescription('Too common.'))
    await userEvent.click(screen.getByRole('button', { name: 'Set the new password' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Unable to reach the server.')
  })

  it('offers a new link when the old one does not work any more', async () => {
    vi.mocked(choosePassword).mockRejectedValue(new ApiError(400, 'INVALID_RESET_LINK', 'Not valid any more.'))
    renderApp('/reset-password#token=t')
    await fill('Brand-New-Pass-7')
    expect(await screen.findByRole('heading', { name: 'This link does not work' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ask for a new link' })).toHaveAttribute('href', '/forgot-password')
  })

  it('says so when the address has no token', () => {
    renderApp('/reset-password')
    expect(screen.getByRole('heading', { name: 'This link does not work' })).toBeInTheDocument()
    expect(screen.getByText(/open the link from the email once more/i)).toBeInTheDocument()
  })
})
