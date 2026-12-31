import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { listAudit } from '../../api/admin'
import { ApiError } from '../../api/client'
import { fetchDashboardInsights, fetchDashboardSummary } from '../../api/dashboard'
import type { DashboardInsights, DashboardSummary, DueTask } from '../../api/types'
import { renderApp } from '../../test/renderApp'
import { intensityStep } from './heatmap'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './DashboardPage'

vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), fetchDashboardInsights: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))
vi.mock('../../api/admin', () => ({ listAudit: vi.fn(), downloadAudit: vi.fn(), getSystemStatus: vi.fn() }))

function summary(overrides: Partial<DashboardSummary> = {}): DashboardSummary {
  return {
    generatedAt: '2026-12-17T10:00:00Z',
    timeZone: 'Asia/Kolkata',
    kpis: { activeProjects: 4, utilizationRate: 0.5, averageCompletionDays: 2.5, atRiskProjects: 1 },
    overdueTasks: 3,
    statusDistribution: [
      { status: 'TODO', count: 10 },
      { status: 'IN_PROGRESS', count: 5 },
      { status: 'IN_REVIEW', count: 0 },
      { status: 'DONE', count: 5 },
      { status: 'BLOCKED', count: 0 },
    ],
    priorityDistribution: [
      { priority: 'HIGH', count: 7 },
      { priority: 'LOW', count: 2 },
    ],
    teamActivity: {
      from: '2026-12-11',
      to: '2026-12-17',
      totalEvents: 6,
      changeVsPreviousPeriod: 0.25,
      cells: [
        { date: '2026-12-15', hour: 9, count: 4 },
        { date: '2026-12-16', hour: 14, count: 2 },
      ],
    },
    teamWorkload: [{ userId: 9, fullName: 'Kim Lee', jobTitle: 'Developer', active: true, activeTasks: 8, overdueTasks: 2, status: 'HIGH' }],
    ...overrides,
  }
}

function dueTask(id: number, overrides: Partial<DueTask> = {}): DueTask {
  return {
    id,
    title: `Task ${id}`,
    projectId: 1,
    projectName: 'Website relaunch',
    assigneeUserId: 9,
    assigneeName: 'Kim Lee',
    status: 'TODO',
    priority: 'MEDIUM',
    dueAt: '2026-12-17T18:29:59Z',
    overdue: false,
    ...overrides,
  }
}

const LATE = { dueAt: '2026-12-10T18:29:59Z', overdue: true }

function insights(overrides: Partial<DashboardInsights> = {}): DashboardInsights {
  return {
    generatedAt: '2026-12-17T10:00:00Z',
    timeZone: 'Asia/Kolkata',
    myTasks: { total: 2, overdue: 1, tasks: [dueTask(1, { title: 'Call the printer', ...LATE }), dueTask(2)] },
    upcoming: { total: 7, overdue: 0, tasks: [2, 3, 4, 5, 6].map((id) => dueTask(id, id === 6 ? { assigneeUserId: null, assigneeName: null } : {})) },
    overdue: { total: 1, overdue: 1, tasks: [dueTask(1, { title: 'Call the printer', ...LATE })] },
    weeks: [
      { start: '2026-12-07', end: '2026-12-13', created: 3, completed: 1 },
      { start: '2026-12-14', end: '2026-12-17', created: 2, completed: 4 },
    ],
    months: [
      { start: '2026-11-01', end: '2026-11-30', created: 9, completed: 0 },
      { start: '2026-12-01', end: '2026-12-17', created: 5, completed: 12 },
    ],
    workload: [
      { status: 'LIGHT', people: 3 },
      { status: 'BALANCED', people: 1 },
      { status: 'HIGH', people: 0 },
      { status: 'OVERLOADED', people: 0 },
    ],
    risks: {
      total: 6,
      projects: [
        { id: 1, name: 'Website relaunch', endDate: '2026-12-01', endDatePassed: true, overdueTasks: 1, blockedTasks: 2, openTasks: 5, progress: 0.5 },
        { id: 2, name: 'Billing', endDate: null, endDatePassed: false, overdueTasks: 3, blockedTasks: 0, openTasks: 4, progress: 0 },
      ],
    },
    effort: {
      total: { tasks: 3, estimatedMinutes: 600, trackedSeconds: 39_600, tasksLeftOut: 1 },
      projects: [{ id: 1, name: 'Website relaunch', tasks: 3, estimatedMinutes: 600, trackedSeconds: 39_600 }],
    },
    ...overrides,
  }
}

beforeEach(() => {
  vi.mocked(fetchDashboardSummary).mockReset()
  vi.mocked(fetchDashboardInsights).mockReset().mockResolvedValue(insights())
  vi.mocked(listAudit).mockReset().mockResolvedValue({ content: [], page: 0, size: 5, totalElements: 0, totalPages: 0 })
})

describe('DashboardPage', () => {
  it('shows a loading state, then the widgets with live values', async () => {
    vi.mocked(fetchDashboardSummary).mockResolvedValue(summary())
    renderApp('/dashboard', 'PROJECT_MANAGER')

    expect(screen.getByText(/loading dashboard/i)).toBeInTheDocument()

    const kpis = await screen.findByRole('list', { name: /key metrics/i })
    expect(within(kpis).getByText('4')).toBeInTheDocument()
    expect(within(kpis).getByText('50%')).toBeInTheDocument()
    expect(within(kpis).getByText('2.5')).toBeInTheDocument()

    const statusLegend = screen.getByRole('list', { name: /task status legend/i })
    const todo = within(statusLegend).getByText('To do').closest('li')!
    expect(todo).toHaveTextContent('10')
    expect(todo).toHaveTextContent('50%')
    expect(within(statusLegend).getByText('Overdue').closest('li')).toHaveTextContent('3')

    expect(screen.getByRole('img', { name: /open tasks by priority, 9 total/i })).toBeInTheDocument()
    expect(screen.getByText('+25% vs previous week')).toBeInTheDocument()

    const workload = screen.getByRole('table', { name: /team workload/i })
    expect(within(workload).getByText('Kim Lee')).toBeInTheDocument()
    expect(within(workload).getByText('High load')).toBeInTheDocument()
  })

  it("asks for the summary in the viewer's time zone", async () => {
    vi.mocked(fetchDashboardSummary).mockResolvedValue(summary())
    renderApp('/dashboard', 'EMPLOYEE')
    await screen.findByRole('list', { name: /key metrics/i })
    expect(fetchDashboardSummary).toHaveBeenCalledWith('Asia/Kolkata')
  })

  it('says how each metric is calculated', async () => {
    vi.mocked(fetchDashboardSummary).mockResolvedValue(summary())
    renderApp('/dashboard', 'EMPLOYEE')
    const kpis = await screen.findByRole('list', { name: /key metrics/i })
    expect(within(kpis).getByText('Team members with open tasks')).toBeInTheDocument()
    expect(within(kpis).getByText('Tasks finished in the last 30 days')).toBeInTheDocument()
    expect(within(kpis).getByText('Overdue tasks or past end date')).toBeInTheDocument()
  })

  it('marks deactivated people who still hold open tasks', async () => {
    vi.mocked(fetchDashboardSummary).mockResolvedValue(
      summary({
        teamWorkload: [
          { userId: 9, fullName: 'Kim Lee', jobTitle: null, active: false, activeTasks: 2, overdueTasks: 0, status: 'BALANCED' },
          { userId: 10, fullName: 'Ola Berg', jobTitle: null, active: true, activeTasks: 1, overdueTasks: 0, status: 'LIGHT' },
        ],
      }),
    )
    renderApp('/dashboard', 'PROJECT_MANAGER')
    const workload = await screen.findByRole('table', { name: /team workload/i })
    const kim = within(workload).getByText('Kim Lee').closest('tr')!
    const ola = within(workload).getByText('Ola Berg').closest('tr')!
    expect(within(kim).getByText('Inactive')).toBeInTheDocument()
    expect(within(ola).queryByText('Inactive')).not.toBeInTheDocument()
  })

  it('labels metrics that cannot be calculated instead of inventing a number', async () => {
    vi.mocked(fetchDashboardSummary).mockResolvedValue(
      summary({ kpis: { activeProjects: 2, utilizationRate: null, averageCompletionDays: null, atRiskProjects: 0 } }),
    )
    renderApp('/dashboard', 'EMPLOYEE')
    const kpis = await screen.findByRole('list', { name: /key metrics/i })
    expect(within(kpis).getAllByText('Unavailable')).toHaveLength(2)
  })

  it('shows an error state with retry', async () => {
    vi.mocked(fetchDashboardSummary)
      .mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', 'Dashboard service is down.'))
      .mockResolvedValueOnce(summary())
    renderApp('/dashboard', 'EMPLOYEE')

    expect(await screen.findByText('Dashboard service is down.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('list', { name: /key metrics/i })).toBeInTheDocument()
  })

  it('shows an empty state for a user with no projects', async () => {
    vi.mocked(fetchDashboardSummary).mockResolvedValue(
      summary({
        kpis: { activeProjects: 0, utilizationRate: null, averageCompletionDays: null, atRiskProjects: 0 },
        statusDistribution: [],
      }),
    )
    renderApp('/dashboard', 'EMPLOYEE')
    expect(await screen.findByText(/no projects yet/i)).toBeInTheDocument()
    expect(screen.getByText(/your project manager will add you/i)).toBeInTheDocument()
  })
})

describe('Dashboard: deadlines, trends, workload, risks and effort', () => {
  beforeEach(() => void vi.mocked(fetchDashboardSummary).mockResolvedValue(summary()))

  it('lists what is due, with links to the tasks', async () => {
    renderApp('/dashboard', 'EMPLOYEE')

    const mine = await screen.findByRole('region', { name: 'My tasks for today' })
    expect(mine).toHaveTextContent('2 tasks, 1 overdue')
    expect(within(mine).getByRole('link', { name: 'Call the printer' })).toHaveAttribute('href', '/tasks/1')
    expect(within(mine).getByText('Call the printer').closest('li')).toHaveTextContent('10 Dec 2026· Overdue')
    expect(mine).not.toHaveTextContent('Kim Lee') // it is always the reader

    const upcoming = screen.getByRole('region', { name: 'Upcoming deadlines' })
    expect(upcoming).toHaveTextContent('7 tasks in the next 7 days')
    expect(within(upcoming).getAllByRole('listitem')).toHaveLength(5)
    expect(upcoming).toHaveTextContent('and 2 more')
    expect(within(upcoming).getByText('Task 3').closest('li')).toHaveTextContent('Website relaunch · Kim Lee')
    expect(within(upcoming).getByText('Task 6').closest('li')).toHaveTextContent('Unassigned')

    const overdue = screen.getByRole('region', { name: 'Overdue tasks' })
    expect(overdue).toHaveTextContent('1 task past the due date')
    expect(within(overdue).getByRole('link', { name: 'See all: Overdue tasks' })).toHaveAttribute('href', '/tasks?due=overdue')
    expect(fetchDashboardInsights).toHaveBeenCalledWith('Asia/Kolkata')
  })

  it('shows trends per week and per month', async () => {
    renderApp('/dashboard', 'EMPLOYEE')
    const weekly = await screen.findByRole('region', { name: 'Weekly productivity' })
    expect(weekly).toHaveTextContent('5 created, 5 completed.')
    await userEvent.click(within(weekly).getByRole('button', { name: 'Show table' }))
    expect(within(weekly).getAllByRole('row')[2]).toHaveTextContent('14 Dec – 17 Dec 202624')

    const months = screen.getByRole('list', { name: 'Completed tasks per month' })
    expect(within(months).getByText('December 2026: 12 completed, 5 created')).toBeInTheDocument()
    expect(within(months).getByText('November 2026: 0 completed, 9 created')).toBeInTheDocument()
  })

  it('shows workload, risks and effort in words', async () => {
    renderApp('/dashboard', 'PROJECT_MANAGER')
    const levels = await screen.findByRole('list', { name: 'People by workload' })
    expect(within(levels).getByText('Light').closest('li')).toHaveTextContent('3 people')
    expect(within(levels).getByText('Balanced').closest('li')).toHaveTextContent('1 person')

    const risks = screen.getByRole('region', { name: 'Project risks' })
    const table = within(risks).getByRole('table', { name: 'Projects at risk' })
    const website = within(table).getByRole('link', { name: 'Website relaunch' }).closest('tr')
    expect(website).toHaveTextContent('1 overdue task')
    expect(website).toHaveTextContent('Should have ended 1 Dec 2026')
    expect(website).toHaveTextContent('50%')
    expect(within(table).getByRole('link', { name: 'Billing' }).closest('tr')).toHaveTextContent('3 overdue tasks')
    expect(risks).toHaveTextContent('and 4 more')

    const effort = screen.getByRole('region', { name: 'Estimated and recorded time' })
    expect(effort).toHaveTextContent('11 h recorded for 10 h estimated: 10% more than estimated')
    expect(within(effort).getByRole('list', { name: 'Estimated and recorded time by project' })).toHaveTextContent('Estimated 10 hRecorded 11 h')
    expect(effort).toHaveTextContent('1 completed task is left out')
  })

  it('says so where there is nothing to show', async () => {
    const none = { total: 0, overdue: 0, tasks: [] }
    const quiet = [{ start: '2026-12-14', end: '2026-12-17', created: 0, completed: 0 }]
    vi.mocked(fetchDashboardInsights).mockResolvedValue(
      insights({
        myTasks: none,
        upcoming: none,
        overdue: none,
        weeks: quiet,
        months: quiet,
        workload: [],
        risks: { total: 0, projects: [] },
        effort: { total: { tasks: 0, estimatedMinutes: 0, trackedSeconds: 0, tasksLeftOut: 2 }, projects: [] },
      }),
    )
    renderApp('/dashboard', 'EMPLOYEE')
    expect(await screen.findByText('Nothing of yours is due today.')).toBeInTheDocument()
    expect(screen.getByText('No task is due in the next 7 days.')).toBeInTheDocument()
    expect(screen.getByText('Nothing is overdue.')).toBeInTheDocument()
    expect(screen.getByText('No tasks were created or completed in this period.')).toBeInTheDocument()
    expect(screen.getByText(/no tasks were completed in the last/i)).toBeInTheDocument()
    expect(screen.getByText(/no project is at risk/i)).toBeInTheDocument()
    expect(screen.getByText(/no completed task has both an estimate and recorded time yet/i)).toHaveTextContent('2 completed tasks are left out')
  })

  it('keeps the rest of the dashboard if they cannot be loaded, and tries again', async () => {
    vi.mocked(fetchDashboardInsights)
      .mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', 'Not now.'))
      .mockResolvedValueOnce(insights())
    renderApp('/dashboard', 'EMPLOYEE')
    expect(await screen.findByText("We couldn't load deadlines and trends")).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'Key metrics' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('region', { name: 'My tasks for today' })).toBeInTheDocument()
  })

  it('shows the newest audit entries to administrators only', async () => {
    vi.mocked(listAudit).mockResolvedValue({
      content: [
        {
          id: 1,
          occurredAt: '2026-12-17T09:00:00Z',
          action: 'TASK_STATUS_CHANGED',
          actor: { id: 9, name: 'Kim Lee' },
          subjectType: 'TASK',
          subjectId: 4,
          subjectName: 'Write report',
          projectId: 1,
          affectedUser: null,
          oldValue: 'TODO',
          newValue: 'DONE',
          requestId: null,
        },
      ],
      page: 0,
      size: 5,
      totalElements: 1,
      totalPages: 1,
    })
    const { unmount } = renderApp('/dashboard', 'ADMIN')
    const list = await screen.findByRole('list', { name: 'Recent audit activity' })
    expect(list).toHaveTextContent('Status changed (To do → Done)')
    expect(list).toHaveTextContent('Kim Lee')
    expect(within(list).getByRole('link', { name: 'Write report' })).toHaveAttribute('href', '/tasks/4')
    expect(listAudit).toHaveBeenCalledWith({ page: 0, size: 5 })
    unmount()

    vi.mocked(listAudit).mockClear()
    renderApp('/dashboard', 'PROJECT_MANAGER')
    await screen.findByRole('region', { name: 'My tasks for today' })
    expect(screen.queryByRole('region', { name: 'Recent audit activity' })).not.toBeInTheDocument()
    expect(listAudit).not.toHaveBeenCalled()
  })

  it('refreshes everything', async () => {
    renderApp('/dashboard', 'ADMIN')
    await screen.findByRole('region', { name: 'My tasks for today' })
    await screen.findByText('No entries yet.')
    await userEvent.click(screen.getByRole('button', { name: 'Refresh' }))
    expect(fetchDashboardSummary).toHaveBeenCalledTimes(2)
    expect(fetchDashboardInsights).toHaveBeenCalledTimes(2)
    expect(listAudit).toHaveBeenCalledTimes(2)
  })
})

describe('intensityStep', () => {
  it('maps zero to the empty step and scales the rest by the maximum', () => {
    expect(intensityStep(0, 10)).toBe(0)
    expect(intensityStep(1, 10)).toBe(1)
    expect(intensityStep(10, 10)).toBe(6)
    expect(intensityStep(5, 0)).toBe(0)
  })
})
