import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { fetchDashboardSummary } from '../../api/dashboard'
import type { DashboardSummary } from '../../api/types'
import { renderApp } from '../../test/renderApp'
import { intensityStep } from './heatmap'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './DashboardPage'

vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))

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

beforeEach(() => vi.mocked(fetchDashboardSummary).mockReset())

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

describe('intensityStep', () => {
  it('maps zero to the empty step and scales the rest by the maximum', () => {
    expect(intensityStep(0, 10)).toBe(0)
    expect(intensityStep(1, 10)).toBe(1)
    expect(intensityStep(10, 10)).toBe(6)
    expect(intensityStep(5, 0)).toBe(0)
  })
})
