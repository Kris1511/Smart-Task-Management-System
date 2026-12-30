import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import {
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  markNotificationUnread,
} from '../../api/notifications'
import type { AppNotification, Page } from '../../api/types'
import { renderApp } from '../../test/renderApp'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './NotificationsPage'

// "Open task" navigates to the task page; keep its requests pending so no real HTTP is sent.
vi.mock('../../api/tasks', () => ({
  getTask: vi.fn(() => new Promise(() => {})),
  listTaskComments: vi.fn(() => new Promise(() => {})),
  listTaskHistory: vi.fn(() => new Promise(() => {})),
}))

// api/notifications is mocked for every test in test/setup.ts; these tests set its answers.

function notification(id: number, overrides: Partial<AppNotification> = {}): AppNotification {
  return {
    id,
    type: 'TASK_ASSIGNED',
    title: 'Task assigned to you',
    message: `Test Manager assigned you “Task ${id}”.`,
    referenceType: 'TASK',
    referenceId: 100 + id,
    read: false,
    createdAt: new Date(Date.now() - 5 * 60_000).toISOString(),
    ...overrides,
  }
}

function page(content: AppNotification[], total = content.length): Page<AppNotification> {
  return { content, page: 0, size: 20, totalElements: total, totalPages: Math.ceil(total / 20) }
}

beforeEach(() => {
  vi.mocked(listNotifications).mockReset()
  vi.mocked(getUnreadNotificationCount).mockReset().mockResolvedValue(1)
  vi.mocked(markNotificationRead).mockReset()
  vi.mocked(markNotificationUnread).mockReset()
  vi.mocked(markAllNotificationsRead).mockReset()
})

describe('NotificationsPage', () => {
  it('lists notifications newest first with unread ones marked', async () => {
    vi.mocked(listNotifications).mockResolvedValue(
      page([
        notification(1),
        notification(2, { type: 'TASK_COMMENTED', title: 'New comment', message: 'Kim commented on “Docs”', read: true }),
      ]),
    )
    renderApp('/notifications', 'EMPLOYEE')

    const list = await screen.findByRole('list', { name: 'Notifications' })
    const items = within(list).getAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveTextContent('(unread)')
    expect(items[0]).toHaveTextContent('5 minutes ago')
    expect(items[1]).not.toHaveTextContent('(unread)')
    expect(within(items[0]).getByRole('link', { name: 'Open task' })).toHaveAttribute('href', '/tasks/101')
    expect(within(items[1]).queryByRole('button', { name: /mark as read/i })).not.toBeInTheDocument()
    expect(listNotifications).toHaveBeenCalledWith({ unread: false, page: 0, size: 20 })
  })

  it('marks one notification as read', async () => {
    vi.mocked(listNotifications).mockResolvedValueOnce(page([notification(1)])).mockResolvedValue(page([notification(1, { read: true })]))
    vi.mocked(markNotificationRead).mockResolvedValue(notification(1, { read: true }))
    renderApp('/notifications', 'EMPLOYEE')

    await userEvent.click(await screen.findByRole('button', { name: /mark as read: test manager assigned you/i }))

    expect(markNotificationRead).toHaveBeenCalledWith(1)
    await waitFor(() => expect(screen.queryByText('(unread)')).not.toBeInTheDocument())
  })

  it('marks one as unread again, to come back to it later', async () => {
    vi.mocked(listNotifications).mockResolvedValueOnce(page([notification(1, { read: true })])).mockResolvedValue(page([notification(1)]))
    vi.mocked(markNotificationUnread).mockResolvedValue(notification(1))
    renderApp('/notifications', 'EMPLOYEE')

    await userEvent.click(await screen.findByRole('button', { name: /mark as unread: test manager assigned you/i }))

    expect(markNotificationUnread).toHaveBeenCalledWith(1)
    expect(await screen.findByText('(unread)')).toBeInTheDocument()
  })

  it('opening the task marks the notification read', async () => {
    vi.mocked(listNotifications).mockResolvedValue(page([notification(1)]))
    vi.mocked(markNotificationRead).mockResolvedValue(notification(1, { read: true }))
    const { router } = renderApp('/notifications', 'EMPLOYEE')

    await userEvent.click(await screen.findByRole('link', { name: 'Open task' }))

    expect(markNotificationRead).toHaveBeenCalledWith(1)
    await waitFor(() => expect(router.state.location.pathname).toBe('/tasks/101'))
  })

  it('filters to unread and keeps the filter in the URL', async () => {
    vi.mocked(listNotifications).mockResolvedValue(page([notification(1)]))
    const { router } = renderApp('/notifications', 'EMPLOYEE')
    await screen.findByRole('list', { name: 'Notifications' })

    await userEvent.click(screen.getByRole('button', { name: /unread/i }))

    await waitFor(() => expect(listNotifications).toHaveBeenLastCalledWith({ unread: true, page: 0, size: 20 }))
    expect(router.state.location.search).toBe('?filter=unread')
    expect(screen.getByRole('button', { name: /unread/i })).toHaveAttribute('aria-pressed', 'true')
  })

  it('marks everything as read, and disables the button when nothing is unread', async () => {
    vi.mocked(listNotifications).mockResolvedValue(page([notification(1)]))
    vi.mocked(markAllNotificationsRead).mockResolvedValue(1)
    renderApp('/notifications', 'EMPLOYEE')
    const button = await screen.findByRole('button', { name: /mark all as read/i })
    await waitFor(() => expect(button).toBeEnabled())

    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    await userEvent.click(button)

    expect(markAllNotificationsRead).toHaveBeenCalledTimes(1)
    await waitFor(() => expect(screen.getByRole('button', { name: /mark all as read/i })).toBeDisabled())
  })

  it('shows the empty states', async () => {
    vi.mocked(listNotifications).mockResolvedValue(page([]))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    renderApp('/notifications?filter=unread', 'EMPLOYEE')
    expect(await screen.findByText('No unread notifications')).toBeInTheDocument()
  })

  it('shows an error state with retry', async () => {
    vi.mocked(listNotifications)
      .mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Something broke.'))
      .mockResolvedValue(page([notification(1)]))
    renderApp('/notifications', 'EMPLOYEE')

    expect(await screen.findByText('Something broke.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('list', { name: 'Notifications' })).toBeInTheDocument()
  })

  it('reports a failed action', async () => {
    vi.mocked(listNotifications).mockResolvedValue(page([notification(1)]))
    vi.mocked(markNotificationRead).mockRejectedValue(new ApiError(404, 'NOT_FOUND', 'Notification not found.'))
    renderApp('/notifications', 'EMPLOYEE')

    await userEvent.click(await screen.findByRole('button', { name: /mark as read: /i }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Notification not found.')
  })
})

describe('notification bell', () => {
  it('shows the unread count in the header', async () => {
    vi.mocked(listNotifications).mockReturnValue(new Promise(() => {}))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(3)
    renderApp('/notifications', 'EMPLOYEE')
    expect(await screen.findByRole('link', { name: 'Notifications, 3 unread' })).toHaveTextContent('3')
  })

  it('caps large counts', async () => {
    vi.mocked(listNotifications).mockReturnValue(new Promise(() => {}))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(150)
    renderApp('/notifications', 'EMPLOYEE')
    expect(await screen.findByRole('link', { name: 'Notifications, 150 unread' })).toHaveTextContent('99+')
  })

  it('is a plain link when nothing is unread', async () => {
    vi.mocked(listNotifications).mockReturnValue(new Promise(() => {}))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    renderApp('/notifications', 'EMPLOYEE')
    const bell = await screen.findByRole('link', { name: 'Notifications' })
    expect(bell.textContent).toBe('')
  })
})
