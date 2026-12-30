import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { logout } from '../api/auth'
import { fetchDashboardSummary } from '../api/dashboard'
import { listProjectMembers, listProjects } from '../api/projects'
import { getTask, listTaskComments, listTaskHistory, listTasks } from '../api/tasks'
import { listUsers } from '../api/users'
import { testTask } from '../test/fixtures'
import { renderApp } from '../test/renderApp'
// Load the lazy pages up front, so a test's wait covers rendering, not compiling the module.
import '../features/admin/UsersPage'
import '../features/analytics/AnalyticsPage'
import '../features/dashboard/DashboardPage'
import '../features/notifications/NotificationsPage'
import '../features/projects/ProjectsPage'
import '../features/reports/ReportsPage'
import '../features/tasks/TaskDetailPage'
import '../features/tasks/TasksPage'
import '../features/team/TeamPage'

vi.mock('../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))
// Pages are kept loading; their behaviour has its own tests.
vi.mock('../api/analytics', () => ({ fetchAnalytics: vi.fn(() => new Promise(() => {})) }))
vi.mock('../api/team', () => ({ listTeam: vi.fn(() => new Promise(() => {})) }))
vi.mock('../api/reports', () => ({ fetchProjectReport: vi.fn(() => new Promise(() => {})), downloadReport: vi.fn() }))
vi.mock('../api/users', () => ({ listUsers: vi.fn(), createUser: vi.fn(), updateUser: vi.fn(), resetUserPassword: vi.fn() }))
vi.mock('../api/projects', () => ({ listProjects: vi.fn(), getProject: vi.fn(), listProjectMembers: vi.fn(() => new Promise(() => {})) }))
vi.mock('../api/tasks', () => ({
  listTasks: vi.fn(),
  getTask: vi.fn(),
  listTaskComments: vi.fn(),
  listTaskHistory: vi.fn(),
  getProjectProgress: vi.fn(),
}))
vi.mock('../api/auth', () => ({
  login: vi.fn(),
  logout: vi.fn(),
  refreshSession: vi.fn(),
  updateProfile: vi.fn(),
  changePassword: vi.fn(),
}))

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listProjectMembers).mockReturnValue(new Promise(() => {}))
  // Keep data-driven pages loading; their behaviour has its own tests.
  vi.mocked(fetchDashboardSummary).mockReturnValue(new Promise(() => {}))
  vi.mocked(listUsers).mockReturnValue(new Promise(() => {}))
  vi.mocked(listProjects).mockReturnValue(new Promise(() => {}))
  vi.mocked(listTasks).mockReturnValue(new Promise(() => {}))
  vi.mocked(getTask).mockResolvedValue(testTask(7, { title: 'Fix the login bug' }))
  vi.mocked(listTaskComments).mockReturnValue(new Promise(() => {}))
  vi.mocked(listTaskHistory).mockReturnValue(new Promise(() => {}))
  vi.mocked(logout).mockResolvedValue(undefined)
})

describe('route protection', () => {
  it('redirects anonymous users to the login page', async () => {
    const { router } = renderApp('/projects')
    expect(await screen.findByRole('heading', { name: /sign in to your account/i })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
  })

  it('sends signed-in users from / to the dashboard', async () => {
    const { router } = renderApp('/', 'EMPLOYEE')
    expect(await screen.findByText(/loading dashboard/i)).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/dashboard')
  })

  it('blocks non-admins from user management', async () => {
    renderApp('/admin/users', 'PROJECT_MANAGER')
    expect(await screen.findByText(/you don't have access to this page/i)).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: /user management/i })).not.toBeInTheDocument()
  })

  it('blocks employees from reports', async () => {
    renderApp('/reports', 'EMPLOYEE')
    expect(await screen.findByText(/you don't have access to this page/i)).toBeInTheDocument()
  })

  it('allows admins into user management', async () => {
    renderApp('/admin/users', 'ADMIN')
    expect(await screen.findByRole('heading', { name: /user management/i })).toBeInTheDocument()
  })

  it('shows a not-found page for unknown paths', async () => {
    renderApp('/does-not-exist', 'EMPLOYEE')
    expect(await screen.findByText(/page not found/i)).toBeInTheDocument()
  })
})

describe('navigation', () => {
  it('shows the admin and report entries by role', async () => {
    renderApp('/help', 'EMPLOYEE')
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).queryByRole('link', { name: /user management/i })).not.toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: /reports/i })).not.toBeInTheDocument()
    expect(within(nav).getByRole('link', { name: /dashboard/i })).toBeInTheDocument()
  })

  it.each([
    ['/tasks', /^tasks$/i],
    ['/tasks/my', /my tasks/i],
    ['/tasks/7', /fix the login bug/i],
    ['/projects', /^projects$/i],
    ['/analytics', /analytics/i],
    ['/calendar', /calendar/i],
    ['/team', /team members/i],
    ['/reports', /reports/i],
    ['/notifications', /notifications/i],
    ['/profile', /my profile/i],
    ['/settings', /settings/i],
    ['/help', /help & support/i],
  ])('renders %s', async (path, heading) => {
    renderApp(path, 'PROJECT_MANAGER')
    expect(await screen.findByRole('heading', { level: 1, name: heading })).toBeInTheDocument()
  })

  it('logs the user out from the sidebar and ends the server session', async () => {
    const { router } = renderApp('/help', 'EMPLOYEE')
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    await userEvent.click(within(nav).getByRole('button', { name: /logout/i }))
    expect(await screen.findByRole('heading', { name: /sign in to your account/i })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(logout).toHaveBeenCalledOnce()
  })

  it('still signs out locally when the server cannot be reached', async () => {
    vi.mocked(logout).mockRejectedValue(new Error('offline'))
    renderApp('/help', 'EMPLOYEE')
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    await userEvent.click(within(nav).getByRole('button', { name: /logout/i }))
    expect(await screen.findByRole('heading', { name: /sign in to your account/i })).toBeInTheDocument()
  })
})
