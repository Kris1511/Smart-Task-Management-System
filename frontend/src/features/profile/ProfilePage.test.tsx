import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { changePassword, updateProfile } from '../../api/auth'
import { ApiError } from '../../api/client'
import { renderApp, TEST_USERS } from '../../test/renderApp'
import { tokenStore } from '../auth/tokenStore'

vi.mock('../../api/auth', () => ({
  login: vi.fn(),
  logout: vi.fn(),
  refreshSession: vi.fn(),
  updateProfile: vi.fn(),
  changePassword: vi.fn(),
}))

const employee = TEST_USERS.EMPLOYEE

beforeEach(() => {
  vi.mocked(updateProfile).mockReset()
  vi.mocked(changePassword).mockReset()
})

function profileForm() {
  return screen.getByRole('button', { name: 'Save profile' }).closest('form')!
}

function passwordForm() {
  return screen.getByRole('button', { name: 'Change password' }).closest('form')!
}

describe('ProfilePage — profile', () => {
  it('shows the account and saves a new name and job title', async () => {
    vi.mocked(updateProfile).mockResolvedValue({ ...employee, fullName: 'Asha Rao', jobTitle: 'QA Lead' })
    renderApp('/profile', 'EMPLOYEE')

    await screen.findByRole('button', { name: 'Save profile' })
    expect(within(screen.getByRole('main')).getByText(employee.email)).toBeInTheDocument()
    const form = profileForm()
    expect(within(form).getByRole('button', { name: 'Save profile' })).toBeDisabled()

    await userEvent.clear(within(form).getByLabelText(/full name/i))
    await userEvent.type(within(form).getByLabelText(/full name/i), 'Asha Rao')
    await userEvent.type(within(form).getByLabelText(/job title/i), 'QA Lead')
    await userEvent.click(within(form).getByRole('button', { name: 'Save profile' }))

    expect(updateProfile).toHaveBeenCalledWith({ fullName: 'Asha Rao', jobTitle: 'QA Lead' })
    expect(await screen.findByText('Profile saved.')).toBeInTheDocument()
    // The header greeting uses the saved name.
    expect(screen.getByText('Welcome back, Asha!')).toBeInTheDocument()
  })

  it('requires a name', async () => {
    renderApp('/profile', 'EMPLOYEE')
    await screen.findByRole('button', { name: 'Save profile' })
    const form = profileForm()
    await userEvent.clear(within(form).getByLabelText(/full name/i))
    await userEvent.click(within(form).getByRole('button', { name: 'Save profile' }))
    expect(await within(form).findByText('Full name is required.')).toBeInTheDocument()
    expect(updateProfile).not.toHaveBeenCalled()
  })
})

describe('ProfilePage — password', () => {
  it('validates before sending', async () => {
    renderApp('/profile', 'EMPLOYEE')
    await screen.findByRole('button', { name: 'Save profile' })
    const form = passwordForm()
    await userEvent.type(within(form).getByLabelText(/^new password/i), 'lettersonly')
    await userEvent.type(within(form).getByLabelText(/confirm new password/i), 'lettersonly')
    await userEvent.click(within(form).getByRole('button', { name: 'Change password' }))

    expect(within(form).getByText('Enter your current password.')).toBeInTheDocument()
    expect(within(form).getByText('Password must mix letters with numbers or symbols.')).toBeInTheDocument()
    expect(changePassword).not.toHaveBeenCalled()
  })

  it('rejects a confirmation that does not match', async () => {
    renderApp('/profile', 'EMPLOYEE')
    await screen.findByRole('button', { name: 'Save profile' })
    const form = passwordForm()
    await userEvent.type(within(form).getByLabelText(/current password/i), 'Old-Pass-1')
    await userEvent.type(within(form).getByLabelText(/^new password/i), 'New-Pass-22')
    await userEvent.type(within(form).getByLabelText(/confirm new password/i), 'New-Pass-23')
    await userEvent.click(within(form).getByRole('button', { name: 'Change password' }))
    expect(within(form).getByText('Passwords do not match.')).toBeInTheDocument()
  })

  it('changes the password and keeps this browser signed in with the new token', async () => {
    vi.mocked(changePassword).mockResolvedValue({ accessToken: 'fresh-token', tokenType: 'Bearer', expiresIn: 900, user: employee })
    renderApp('/profile', 'EMPLOYEE')
    await screen.findByRole('button', { name: 'Save profile' })
    const form = passwordForm()
    await userEvent.type(within(form).getByLabelText(/current password/i), 'Old-Pass-1')
    await userEvent.type(within(form).getByLabelText(/^new password/i), 'New-Pass-22')
    await userEvent.type(within(form).getByLabelText(/confirm new password/i), 'New-Pass-22')
    await userEvent.click(within(form).getByRole('button', { name: 'Change password' }))

    expect(changePassword).toHaveBeenCalledWith('Old-Pass-1', 'New-Pass-22')
    expect(await screen.findByText(/signed out on your other devices/i)).toBeInTheDocument()
    expect(tokenStore.get()).toBe('fresh-token')
    expect(within(form).getByLabelText(/current password/i)).toHaveValue('')
  })

  it('shows a wrong current password next to the field', async () => {
    vi.mocked(changePassword).mockRejectedValue(
      new ApiError(400, 'BAD_REQUEST', 'Current password is incorrect.', { currentPassword: 'Current password is incorrect.' }),
    )
    renderApp('/profile', 'EMPLOYEE')
    await screen.findByRole('button', { name: 'Save profile' })
    const form = passwordForm()
    await userEvent.type(within(form).getByLabelText(/current password/i), 'Wrong-Pass-1')
    await userEvent.type(within(form).getByLabelText(/^new password/i), 'New-Pass-22')
    await userEvent.type(within(form).getByLabelText(/confirm new password/i), 'New-Pass-22')
    await userEvent.click(within(form).getByRole('button', { name: 'Change password' }))

    const current = within(form).getByLabelText(/current password/i)
    await waitFor(() => expect(current).toHaveAccessibleDescription('Current password is incorrect.'))
    expect(within(form).queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows other errors, such as too many attempts, above the button', async () => {
    vi.mocked(changePassword).mockRejectedValue(
      new ApiError(429, 'TOO_MANY_REQUESTS', 'Too many failed sign-in attempts. Please try again later.'),
    )
    renderApp('/profile', 'EMPLOYEE')
    await screen.findByRole('button', { name: 'Save profile' })
    const form = passwordForm()
    await userEvent.type(within(form).getByLabelText(/current password/i), 'Old-Pass-1')
    await userEvent.type(within(form).getByLabelText(/^new password/i), 'New-Pass-22')
    await userEvent.type(within(form).getByLabelText(/confirm new password/i), 'New-Pass-22')
    await userEvent.click(within(form).getByRole('button', { name: 'Change password' }))
    expect(await within(form).findByRole('alert')).toHaveTextContent('Too many failed sign-in attempts')
  })
})
