import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { getNotificationPreferences, updateNotificationPreferences } from '../../api/notifications'
import type { NotificationPreference } from '../../api/types'
import { renderApp } from '../../test/renderApp'

// api/notifications is mocked for every test in test/setup.ts; these tests set its answers.

const ALL_ON: NotificationPreference[] = [
  { type: 'TASK_ASSIGNED', enabled: true, optional: false },
  { type: 'TASK_UNASSIGNED', enabled: true, optional: false },
  { type: 'TASK_STATUS_CHANGED', enabled: true, optional: true },
  { type: 'TASK_UPDATED', enabled: true, optional: true },
  { type: 'TASK_COMMENTED', enabled: true, optional: true },
  { type: 'TASK_DUE_SOON', enabled: true, optional: true },
]

beforeEach(() => {
  vi.mocked(getNotificationPreferences).mockReset().mockResolvedValue(ALL_ON)
  vi.mocked(updateNotificationPreferences).mockReset()
  localStorage.clear()
})
afterEach(() => localStorage.clear())

describe('SettingsPage — notifications', () => {
  it('lists every type; assignment ones are always on', async () => {
    renderApp('/settings', 'EMPLOYEE')
    const assigned = await screen.findByRole('checkbox', { name: /assigned to a task/i })
    expect(assigned).toBeChecked()
    expect(assigned).toBeDisabled()
    expect(screen.getByRole('checkbox', { name: /comments/i })).toBeEnabled()
    expect(screen.getAllByRole('checkbox')).toHaveLength(6)
  })

  it('switches a type off and shows it was saved', async () => {
    const saved = ALL_ON.map((p) => (p.type === 'TASK_COMMENTED' ? { ...p, enabled: false } : p))
    // Like the server: once saved, reading the preferences returns the new state.
    vi.mocked(updateNotificationPreferences).mockImplementation(async () => {
      vi.mocked(getNotificationPreferences).mockResolvedValue(saved)
      return saved
    })
    renderApp('/settings', 'EMPLOYEE')

    await userEvent.click(await screen.findByRole('checkbox', { name: /comments/i }))

    expect(updateNotificationPreferences).toHaveBeenCalledWith([{ type: 'TASK_COMMENTED', enabled: false }])
    expect(await screen.findByText('Saved.')).toBeInTheDocument()
    // Still off after the list is read again from the server.
    await waitFor(() => expect(getNotificationPreferences).toHaveBeenCalledTimes(2))
    expect(screen.getByRole('checkbox', { name: /comments/i })).not.toBeChecked()
  })

  it('flips the box at once, while the save is still running', async () => {
    vi.mocked(updateNotificationPreferences).mockReturnValue(new Promise(() => {}))
    renderApp('/settings', 'EMPLOYEE')

    const box = await screen.findByRole('checkbox', { name: /comments/i })
    await userEvent.click(box)

    expect(box).not.toBeChecked()
    expect(box).toBeEnabled()
    expect(screen.getByText('Saving…')).toBeInTheDocument()
  })

  it('reports a failed save and puts the box back', async () => {
    vi.mocked(updateNotificationPreferences).mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'Server unavailable.'))
    renderApp('/settings', 'EMPLOYEE')
    await userEvent.click(await screen.findByRole('checkbox', { name: /due soon/i }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Server unavailable.')
    expect(screen.getByRole('checkbox', { name: /due soon/i })).toBeChecked()
  })

  it('shows an error state with retry', async () => {
    vi.mocked(getNotificationPreferences)
      .mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Could not load.'))
      .mockResolvedValue(ALL_ON)
    renderApp('/settings', 'EMPLOYEE')
    expect(await screen.findByText('Could not load.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('checkbox', { name: /comments/i })).toBeInTheDocument()
  })
})

describe('SettingsPage — device and account', () => {
  it('remembers the week start on this device', async () => {
    renderApp('/settings', 'EMPLOYEE')
    const select = await screen.findByRole('combobox', { name: /week starts on/i })
    await userEvent.selectOptions(select, '0')
    expect(localStorage.getItem('taskflow.weekStart')).toBe('0')
    expect(select).toHaveValue('0')
  })

  it('shows the administration section to admins only', async () => {
    renderApp('/settings', 'ADMIN')
    await screen.findByRole('heading', { level: 1, name: 'Settings' })
    const main = screen.getByRole('main')
    expect(within(main).getByText('Administration')).toBeInTheDocument()
    expect(within(main).getByRole('link', { name: /user management/i })).toHaveAttribute('href', '/admin/users')
  })

  it('has no administration section for employees, but links to profile and help', async () => {
    renderApp('/settings', 'EMPLOYEE')
    await screen.findByRole('heading', { level: 1, name: 'Settings' })
    const main = screen.getByRole('main')
    expect(within(main).queryByText('Administration')).not.toBeInTheDocument()
    expect(within(main).getByRole('link', { name: /my profile and password/i })).toHaveAttribute('href', '/profile')
    expect(within(main).getByRole('link', { name: /help & support/i })).toHaveAttribute('href', '/help')
    expect(within(main).getByRole('button', { name: /log out/i })).toBeInTheDocument()
  })
})
