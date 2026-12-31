import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  disableTwoFactor,
  enableTwoFactor,
  endOtherSessions,
  endSession,
  listSessions,
  listSignIns,
  requestTwoFactorCode,
} from '../../api/auth'
import { ApiError } from '../../api/client'
import type { AccountSession, SignInRecord } from '../../api/types'
import { renderApp, TEST_USERS } from '../../test/renderApp'

vi.mock('../../api/auth', () => ({
  login: vi.fn(),
  logout: vi.fn(),
  requestTwoFactorCode: vi.fn(),
  resendTwoFactorCode: vi.fn(),
  enableTwoFactor: vi.fn(),
  disableTwoFactor: vi.fn(),
  listSessions: vi.fn(),
  endSession: vi.fn(),
  endOtherSessions: vi.fn(),
  listSignIns: vi.fn(),
}))

const NOW = new Date().toISOString()
const HERE: AccountSession = {
  id: 'here',
  device: 'Firefox on Windows',
  ipAddress: '203.0.113.7',
  signedInAt: NOW,
  lastActiveAt: NOW,
  current: true,
}
const PHONE: AccountSession = { ...HERE, id: 'phone', device: 'Safari on iPhone', current: false }
const OLD: AccountSession = { ...HERE, id: 'old', device: null, ipAddress: null, signedInAt: null, current: false }

function signIn(id: number, overrides: Partial<SignInRecord>): SignInRecord {
  return {
    id,
    occurredAt: '2026-12-30T08:00:00Z',
    result: 'SIGNED_IN',
    ipAddress: '203.0.113.7',
    device: 'Firefox on Windows',
    endedAt: null,
    endReason: null,
    current: false,
    ...overrides,
  }
}

const historyPage = (content: SignInRecord[]) => ({ content, page: 0, size: 10, totalElements: content.length, totalPages: 1 })
const card = (name: string) => screen.findByRole('region', { name })

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(listSessions).mockResolvedValue([HERE])
  vi.mocked(listSignIns).mockResolvedValue(historyPage([]))
})

describe('SecurityPage — two-factor sign-in', () => {
  const user = TEST_USERS.EMPLOYEE

  it('is turned on with a code and off with the password', async () => {
    vi.mocked(requestTwoFactorCode).mockResolvedValue({ challenge: 'random-value', expiresIn: 600, resendIn: 60, resendsLeft: 3 })
    vi.mocked(enableTwoFactor).mockResolvedValue({ ...user, twoFactorEnabled: true })
    vi.mocked(disableTwoFactor)
      .mockRejectedValueOnce(new ApiError(400, 'BAD_REQUEST', 'Wrong.', { password: 'Current password is incorrect.' }))
      .mockResolvedValue({ ...user, twoFactorEnabled: false })
    renderApp('/profile/security', 'EMPLOYEE')

    const twoFactor = await card('Two-factor sign-in')
    expect(within(twoFactor).getByText('Off')).toBeInTheDocument()
    await userEvent.click(within(twoFactor).getByRole('button', { name: 'Turn on' }))
    await userEvent.type(await within(twoFactor).findByLabelText(/^code/i), '048291')
    await userEvent.click(within(twoFactor).getByRole('button', { name: 'Turn on' }))

    expect(await within(twoFactor).findByText('On')).toBeInTheDocument()
    expect(enableTwoFactor).toHaveBeenCalledWith('random-value', '048291')
    expect(screen.getByText(/two-factor sign-in is on\./i)).toBeInTheDocument()

    await userEvent.click(within(twoFactor).getByRole('button', { name: 'Turn off' }))
    const dialog = screen.getByRole('dialog', { name: /turn off two-factor/i })
    const confirm = () => userEvent.click(within(dialog).getByRole('button', { name: 'Turn off' }))
    await confirm()
    expect(within(dialog).getByText('Enter your password.')).toBeInTheDocument()
    await userEvent.type(within(dialog).getByLabelText(/your password/i), 'Some-Pass-1')
    await confirm()
    expect(await within(dialog).findByText('Current password is incorrect.')).toBeInTheDocument()
    await confirm()
    expect(await within(twoFactor).findByText('Off')).toBeInTheDocument()
  })

  it('says why it cannot be turned on without a mail server', async () => {
    vi.mocked(requestTwoFactorCode).mockRejectedValue(new ApiError(409, 'EMAIL_NOT_SET_UP', 'No mail server.'))
    renderApp('/profile/security', 'EMPLOYEE')
    const twoFactor = await card('Two-factor sign-in')
    await userEvent.click(within(twoFactor).getByRole('button', { name: 'Turn on' }))
    expect(await within(twoFactor).findByRole('alert')).toHaveTextContent('TaskFlow cannot send any yet')
  })

  it('starts again when the code was wrong too often', async () => {
    vi.mocked(requestTwoFactorCode).mockResolvedValue({ challenge: 'random-value', expiresIn: 600, resendIn: 60, resendsLeft: 3 })
    vi.mocked(enableTwoFactor).mockRejectedValue(new ApiError(400, 'CODE_EXPIRED', 'The code was wrong too often. Please start again.'))
    renderApp('/profile/security', 'EMPLOYEE')
    const twoFactor = await card('Two-factor sign-in')
    await userEvent.click(within(twoFactor).getByRole('button', { name: 'Turn on' }))
    await userEvent.type(await within(twoFactor).findByLabelText(/^code/i), '111111')
    await userEvent.click(within(twoFactor).getByRole('button', { name: 'Turn on' }))
    expect(await within(twoFactor).findByRole('alert')).toHaveTextContent('wrong too often')
    expect(within(twoFactor).queryByLabelText(/^code/i)).not.toBeInTheDocument()
  })
})

describe('SecurityPage — sessions', () => {
  it('lists them, and ends one other session', async () => {
    vi.mocked(listSessions).mockResolvedValueOnce([HERE, PHONE, OLD]).mockResolvedValue([HERE, OLD])
    vi.mocked(endSession).mockResolvedValue()
    renderApp('/profile/security', 'EMPLOYEE')

    const sessions = await card('Where you are signed in')
    const [here, , old] = await within(sessions).findAllByRole('listitem')
    expect(here).toHaveTextContent('Firefox on Windows · 203.0.113.7')
    expect(here).toHaveTextContent('active now')
    expect(within(here).getByText('This browser')).toBeInTheDocument()
    expect(within(here).queryByRole('button')).not.toBeInTheDocument()
    expect(old).toHaveTextContent(/^Unknown device/)

    await userEvent.click(within(sessions).getByRole('button', { name: 'Sign out Safari on iPhone' }))
    expect(await screen.findByText('Safari on iPhone was signed out.')).toBeInTheDocument()
    expect(endSession).toHaveBeenCalledWith('phone')
    await waitFor(() => expect(within(sessions).getAllByRole('listitem')).toHaveLength(2))
    expect(listSignIns).toHaveBeenCalledTimes(2) // the history shows the end
  })

  it('ends all others after a confirmation', async () => {
    vi.mocked(listSessions).mockResolvedValueOnce([HERE, PHONE]).mockResolvedValue([HERE])
    vi.mocked(endOtherSessions).mockResolvedValue()
    renderApp('/profile/security', 'EMPLOYEE')
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out everywhere else' }))
    expect(endOtherSessions).not.toHaveBeenCalled()

    const dialog = screen.getByRole('dialog', { name: 'Sign out everywhere else?' })
    await userEvent.click(within(dialog).getByRole('button', { name: 'Sign out everywhere else' }))

    expect(await screen.findByText('You are now signed in only here.')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Sign out everywhere else' })).not.toBeInTheDocument())
  })

  it('shows an error and looks again when a session had ended already', async () => {
    vi.mocked(listSessions).mockResolvedValue([HERE, PHONE])
    vi.mocked(endSession).mockRejectedValue(new ApiError(404, 'NOT_FOUND', 'This session has ended already.'))
    renderApp('/profile/security', 'EMPLOYEE')
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out Safari on iPhone' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('This session has ended already.')
    await waitFor(() => expect(listSessions).toHaveBeenCalledTimes(2))
  })

  it('shows an error with retry', async () => {
    vi.mocked(listSessions).mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', 'Try again shortly.'))
    renderApp('/profile/security', 'EMPLOYEE')
    const sessions = await card('Where you are signed in')
    await userEvent.click(await within(sessions).findByRole('button', { name: 'Try again' }))
    expect(await within(sessions).findByText('This browser')).toBeInTheDocument()
  })
})

describe('SecurityPage — sign-in history', () => {
  it('shows every attempt and how sessions ended', async () => {
    vi.mocked(listSignIns).mockResolvedValue(
      historyPage([
        signIn(4, { current: true }),
        signIn(3, { result: 'WRONG_CODE', device: 'Chrome on Android' }),
        signIn(2, { result: 'CODE_NOT_ENTERED', device: null, ipAddress: null }),
        signIn(1, { endedAt: '2026-12-30T09:00:00Z', endReason: 'ENDED_BY_USER' }),
      ]),
    )
    renderApp('/profile/security', 'EMPLOYEE')
    const history = await card('Sign-in history')
    const items = await within(history).findAllByRole('listitem')
    expect(items[0]).toHaveTextContent('This browser')
    expect(items[1]).toHaveTextContent('Right password, but wrong code')
    expect(items[1]).toHaveTextContent('Chrome on Android · 203.0.113.7')
    expect(items[2]).toHaveTextContent('Right password, but no code')
    expect(items[2]).toHaveTextContent('Unknown device')
    expect(items[3]).toHaveTextContent('Ended from another device on')
    expect(listSignIns).toHaveBeenCalledWith(0, 10)
  })

  it('has pages', async () => {
    vi.mocked(listSignIns).mockResolvedValue({ content: [signIn(1, {})], page: 0, size: 10, totalElements: 11, totalPages: 2 })
    renderApp('/profile/security', 'EMPLOYEE')
    const history = await card('Sign-in history')
    await userEvent.click(await within(history).findByRole('button', { name: 'Next' }))
    await waitFor(() => expect(listSignIns).toHaveBeenLastCalledWith(1, 10))
  })

  it('is reached from the profile', async () => {
    renderApp('/profile', 'EMPLOYEE')
    await userEvent.click(await screen.findByRole('link', { name: 'Security' }))
    expect(await screen.findByRole('heading', { level: 1, name: 'Security' })).toBeInTheDocument()
    expect(await screen.findByText('No sign-ins yet')).toBeInTheDocument()
  })
})
