import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { connectLive, type LiveHandlers, type LiveMessage } from '../../api/live'
import { getUnreadNotificationCount, listNotifications, markNotificationRead } from '../../api/notifications'
import { listProjects } from '../../api/projects'
import { listTasks } from '../../api/tasks'
import type { AppNotification } from '../../api/types'
import { testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import '../tasks/TasksPage'
import './NotificationsPage'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn() }))
vi.mock('../../api/tasks', () => ({
  listTasks: vi.fn(),
  getTask: vi.fn(() => new Promise(() => {})),
}))

// api/live is mocked for every test in test/setup.ts; here the test plays the server.
let server: LiveHandlers
const close = vi.fn()
const say = (message: LiveMessage) => act(() => server.onMessage(message))

function notification(id: number, overrides: Partial<AppNotification> = {}): AppNotification {
  return {
    id,
    type: 'TASK_MENTIONED',
    title: 'You were mentioned',
    message: `Rosa mentioned you on “Task ${id}”.`,
    referenceType: 'TASK',
    referenceId: 100 + id,
    read: false,
    createdAt: new Date().toISOString(),
    ...overrides,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(connectLive).mockImplementation((handlers) => {
    server = handlers
    return { close }
  })
  vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
  vi.mocked(listProjects).mockResolvedValue({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 })
  vi.mocked(listTasks).mockResolvedValue({ content: [testTask(1, { title: 'Old title' })], page: 0, size: 20, totalElements: 1, totalPages: 1 })
})

describe('live updates', () => {
  it('shows a new notification at once, with the count and the way to the task', async () => {
    vi.mocked(markNotificationRead).mockResolvedValue(notification(5, { read: true }))
    const { router } = renderApp('/tasks', 'EMPLOYEE')
    await screen.findByText('Old title')
    say({ type: 'ready', unreadCount: 3 })
    expect(await screen.findByRole('link', { name: 'Notifications, 3 unread' })).toBeInTheDocument()

    say({ type: 'notification', notification: notification(4), unreadCount: 4 })
    say({ type: 'notification', notification: notification(5), unreadCount: 5 })
    expect(await screen.findByRole('link', { name: 'Notifications, 5 unread' })).toBeInTheDocument()
    expect(screen.getByText('Rosa mentioned you on “Task 5”.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '1 more' })).toHaveAttribute('href', '/notifications')

    await userEvent.click(screen.getByRole('link', { name: 'Open task' }))
    expect(router.state.location.pathname).toBe('/tasks/105')
    expect(markNotificationRead).toHaveBeenCalledWith(5)
    expect(screen.queryByText('Rosa mentioned you on “Task 5”.')).not.toBeInTheDocument()
  })

  it('follows changes of others: several at once reload a list one time', async () => {
    renderApp('/tasks', 'EMPLOYEE')
    await screen.findByText('Old title')
    const before = vi.mocked(listTasks).mock.calls.length
    vi.mocked(listTasks).mockResolvedValue({ content: [testTask(1, { title: 'New title' })], page: 0, size: 20, totalElements: 1, totalPages: 1 })
    for (let i = 0; i < 5; i++) say({ type: 'project-changed', projectId: 1 })
    expect(await screen.findByText('New title')).toBeInTheDocument()
    expect(vi.mocked(listTasks).mock.calls.length).toBe(before + 1)
  })

  it('reloads after an interruption, since nobody announced what happened meanwhile', async () => {
    renderApp('/tasks', 'EMPLOYEE')
    await screen.findByText('Old title')
    const before = vi.mocked(listTasks).mock.calls.length
    say({ type: 'ready', unreadCount: 0 })
    act(() => server.onConnected(false))
    say({ type: 'ready', unreadCount: 0 })
    await waitFor(() => expect(vi.mocked(listTasks).mock.calls.length).toBe(before + 1))
  })

  it('adds new ones to the open list of notifications instead of covering it', async () => {
    renderApp('/notifications', 'EMPLOYEE')
    await screen.findByText('No notifications yet')
    vi.mocked(listNotifications).mockResolvedValue({
      content: [notification(6, { type: 'PROJECT_MEMBER_ADDED', title: 'Added to a project', referenceType: 'PROJECT', referenceId: 9 })],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    })
    say({ type: 'notification', notification: notification(6), unreadCount: 1 })
    const list = await screen.findByRole('list', { name: 'Notifications' })
    expect(within(list).getByRole('link', { name: 'Open project' })).toHaveAttribute('href', '/projects/9')
    expect(screen.queryByRole('button', { name: 'Dismiss notification' })).not.toBeInTheDocument()
  })

  it('is connected only while somebody is signed in', async () => {
    const page = renderApp('/login')
    await screen.findByRole('heading', { name: /sign in/i })
    expect(connectLive).not.toHaveBeenCalled()
    page.unmount()
    renderApp('/notifications', 'EMPLOYEE').unmount()
    expect(connectLive).toHaveBeenCalledTimes(1)
    expect(close).toHaveBeenCalledTimes(1)
  })
})
