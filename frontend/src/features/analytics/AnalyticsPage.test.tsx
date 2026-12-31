import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fetchAnalytics } from '../../api/analytics'
import { ApiError } from '../../api/client'
import { listProjects } from '../../api/projects'
import type { AnalyticsSummary } from '../../api/types'
import { testProject, testProjectRow } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import './AnalyticsPage'

vi.mock('../../api/analytics', () => ({ fetchAnalytics: vi.fn() }))
vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))
vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))

function summary(overrides: Partial<AnalyticsSummary> = {}): AnalyticsSummary {
  return {
    generatedAt: '2026-12-18T10:00:00Z',
    timeZone: 'Asia/Kolkata',
    from: '2026-12-16',
    to: '2026-12-18',
    granularity: 'DAY',
    totals: { created: 5, completed: 2, open: 7, overdue: 1 },
    trend: [
      { start: '2026-12-16', end: '2026-12-16', created: 1, completed: 0 },
      { start: '2026-12-17', end: '2026-12-17', created: 1, completed: 1 },
      { start: '2026-12-18', end: '2026-12-18', created: 3, completed: 1 },
    ],
    statusDistribution: [
      { status: 'TODO', count: 4 },
      { status: 'IN_PROGRESS', count: 3 },
      { status: 'IN_REVIEW', count: 0 },
      { status: 'DONE', count: 2 },
      { status: 'BLOCKED', count: 0 },
    ],
    priorityDistribution: [
      { priority: 'LOW', count: 2 },
      { priority: 'MEDIUM', count: 3 },
      { priority: 'HIGH', count: 1 },
      { priority: 'URGENT', count: 1 },
    ],
    projects: [testProjectRow(1, { name: 'Website relaunch' })],
    workload: [
      { userId: 4, fullName: 'Asha Rao', jobTitle: null, active: true, activeTasks: 3, overdueTasks: 1, status: 'HIGH' },
    ],
    performance: {
      createdBefore: 4,
      completedBefore: 5,
      averageCompletionDays: 1,
      onTime: 3,
      late: 1,
      onTimeRate: 0.75,
      effort: { tasks: 2, estimatedMinutes: 300, trackedSeconds: 19_800, tasksLeftOut: 1 },
    },
    ...overrides,
  }
}

beforeEach(() => {
  // Only the clock is fake: "today" is 18 Dec 2026, timers stay real for user events.
  vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 11, 18, 10, 0) })
  vi.mocked(fetchAnalytics).mockReset()
  vi.mocked(listProjects).mockResolvedValue({ content: [testProject(1, { name: 'Website relaunch' }), testProject(2)], page: 0, size: 100, totalElements: 2, totalPages: 1 })
})
afterEach(() => vi.useRealTimers())

describe('AnalyticsPage', () => {
  it('shows the period figures from the API for the last 30 days by default', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(summary())
    renderApp('/analytics', 'EMPLOYEE')

    const totals = await screen.findByRole('list', { name: 'Period totals' })
    expect(within(totals).getByText('Tasks created').closest('li')).toHaveTextContent('5')
    expect(within(totals).getByText('Overdue tasks').closest('li')).toHaveTextContent('1')
    expect(fetchAnalytics).toHaveBeenCalledWith({ from: '2026-11-19', to: '2026-12-18', tz: 'Asia/Kolkata', projectId: undefined })

    expect(screen.getByRole('heading', { name: 'Created vs completed' })).toBeInTheDocument()
    const projects = screen.getByRole('table', { name: 'Project progress' })
    expect(within(projects).getByRole('link', { name: 'Website relaunch' })).toHaveAttribute('href', '/projects/1')
    expect(within(projects).getByRole('progressbar')).toHaveAttribute('aria-valuetext', '1 of 4 tasks done')
    expect(screen.getByRole('table', { name: 'Team workload' })).toHaveTextContent('Asha Rao')
    expect(screen.getByRole('link', { name: 'See everyone' })).toHaveAttribute('href', '/team?sort=workload,desc')
  })

  it('says how the completed tasks went', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(summary())
    renderApp('/analytics', 'EMPLOYEE')

    const tiles = await screen.findByRole('list', { name: 'Performance' })
    const tile = (label: string) => within(tiles).getByText(label).closest('li')
    expect(tile('Completed, against the period before')).toHaveTextContent('−3')
    expect(tile('Completed, against the period before')).toHaveTextContent('2 now, 5 before')
    expect(tile('Average completion time')).toHaveTextContent('1.0day')
    expect(tile('Completed on time')).toHaveTextContent('75%')
    expect(tile('Completed on time')).toHaveTextContent('3 of 4 tasks with a due date')
    expect(tile('Recorded of the estimated time')).toHaveTextContent('110%')
    expect(tile('Recorded of the estimated time')).toHaveTextContent('5 h 30 min of 5 h, 2 tasks')
  })

  it('labels performance figures that cannot be calculated', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(
      summary({
        performance: {
          createdBefore: 0,
          completedBefore: 2,
          averageCompletionDays: null,
          onTime: 0,
          late: 0,
          onTimeRate: null,
          effort: { tasks: 0, estimatedMinutes: 0, trackedSeconds: 0, tasksLeftOut: 2 },
        },
      }),
    )
    renderApp('/analytics', 'EMPLOYEE')
    const tiles = await screen.findByRole('list', { name: 'Performance' })
    expect(within(tiles).getAllByText('Unavailable')).toHaveLength(3)
    expect(within(tiles).getByText('±0')).toBeInTheDocument()
  })

  it('offers the trend as a table', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(summary())
    renderApp('/analytics', 'EMPLOYEE')

    await userEvent.click(await screen.findByRole('button', { name: 'Show table' }))
    const table = screen.getByRole('table', { name: /tasks created and completed per day/i })
    const rows = within(table).getAllByRole('row')
    expect(rows).toHaveLength(4)
    expect(rows[3]).toHaveTextContent(/18 Dec 2026\s*3\s*1/)
    expect(screen.getByRole('button', { name: 'Show chart' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('refetches for another period and project, keeping them in the URL', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(summary())
    const { router } = renderApp('/analytics', 'PROJECT_MANAGER')
    await screen.findByRole('list', { name: 'Period totals' })

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Period' }), 'Last 7 days')
    await waitFor(() => expect(fetchAnalytics).toHaveBeenLastCalledWith(expect.objectContaining({ from: '2026-12-12', to: '2026-12-18' })))

    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Project' }), 'Website relaunch')
    await waitFor(() => expect(fetchAnalytics).toHaveBeenLastCalledWith(expect.objectContaining({ projectId: 1 })))
    expect(router.state.location.search).toBe('?period=7d&project=1')
  })

  it('validates a custom range before asking the server', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(summary())
    renderApp('/analytics?period=custom&from=2026-12-10&to=2026-12-01', 'EMPLOYEE')

    expect(await screen.findByRole('alert')).toHaveTextContent('The start date must be on or before the end date.')
    expect(screen.getByLabelText('From')).toHaveAttribute('aria-invalid', 'true')
    expect(fetchAnalytics).not.toHaveBeenCalled()
  })

  it('explains an empty scope', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(summary({ projects: [], workload: [], totals: { created: 0, completed: 0, open: 0, overdue: 0 } }))
    renderApp('/analytics', 'EMPLOYEE')
    expect(await screen.findByText('Nothing to analyse yet')).toBeInTheDocument()
  })

  it('says so when nothing happened in the period', async () => {
    vi.mocked(fetchAnalytics).mockResolvedValue(summary({ totals: { created: 0, completed: 0, open: 7, overdue: 1 } }))
    renderApp('/analytics', 'EMPLOYEE')
    expect(await screen.findByText('No tasks were created or completed in this period.')).toBeInTheDocument()
  })

  it('shows the server error and retries', async () => {
    vi.mocked(fetchAnalytics).mockRejectedValueOnce(new ApiError(404, 'NOT_FOUND', 'Project not found.'))
    vi.mocked(fetchAnalytics).mockResolvedValueOnce(summary())
    renderApp('/analytics?project=99', 'EMPLOYEE')

    expect(await screen.findByText('Project not found.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('list', { name: 'Period totals' })).toBeInTheDocument()
  })
})
