import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { downloadAudit } from '../../api/admin'
import { ApiError } from '../../api/client'
import { listProjects } from '../../api/projects'
import { downloadReport, fetchProductivityReport, fetchProjectReport } from '../../api/reports'
import { fetchTimeReport } from '../../api/timeTracking'
import type { ProductivityReport, ProjectReport, TimeReport } from '../../api/types'
import { testProject, testProjectRow } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import { saveFile } from '../../utils/saveFile'
import './ReportsPage'

vi.mock('../../api/reports', () => ({ fetchProjectReport: vi.fn(), fetchProductivityReport: vi.fn(), downloadReport: vi.fn() }))
vi.mock('../../api/admin', () => ({ listAudit: vi.fn(), downloadAudit: vi.fn(), getSystemStatus: vi.fn() }))
vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))
vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../utils/saveFile', () => ({ saveFile: vi.fn() }))

const report: ProjectReport = {
  generatedAt: '2026-12-18T10:00:00Z',
  timeZone: 'Asia/Kolkata',
  from: '2026-11-19',
  to: '2026-12-18',
  totals: { created: 6, completed: 3, open: 9, overdue: 0 },
  projects: [testProjectRow(1, { name: 'Website relaunch' }), testProjectRow(2, { name: 'Billing', total: 0, done: 0, open: 0, overdue: 0, progress: null })],
}

const timeReport: TimeReport = {
  generatedAt: '2026-12-18T10:00:00Z',
  timeZone: 'Asia/Kolkata',
  from: '2026-11-19',
  to: '2026-12-18',
  trackedSeconds: 12_600,
  projects: [{ id: 1, name: 'Website relaunch', trackedSeconds: 12_600, people: 2 }],
  people: [
    { userId: 3, fullName: 'Nila Employee', trackedSeconds: 9000, tasks: 2 },
    { userId: 2, fullName: 'Test Manager', trackedSeconds: 3600, tasks: 1 },
  ],
  tasks: [
    { id: 7, title: 'Build login page', projectId: 1, projectName: 'Website relaunch', trackedSeconds: 7200, estimatedMinutes: 120, totalSeconds: 9000 },
    { id: 8, title: 'Write docs', projectId: 1, projectName: 'Website relaunch', trackedSeconds: 3600, estimatedMinutes: 90, totalSeconds: 3600 },
    { id: 9, title: 'Fix typo', projectId: 1, projectName: 'Website relaunch', trackedSeconds: 1800, estimatedMinutes: null, totalSeconds: 1800 },
  ],
}

const productivity: ProductivityReport = {
  generatedAt: '2026-12-18T10:00:00Z',
  timeZone: 'Asia/Kolkata',
  from: '2026-11-19',
  to: '2026-12-18',
  totals: { completed: 5, completedUnassigned: 1, onTime: 3, late: 1, onTimeRate: 0.75, averageCompletionDays: 2.5, trackedSeconds: 9000 },
  people: [
    { userId: 3, fullName: 'Nila Employee', jobTitle: 'Designer', active: true, completed: 4, onTime: 3, late: 1, onTimeRate: 0.75, averageCompletionDays: 2.25, openTasks: 6, overdueTasks: 2, trackedSeconds: 9000 },
    { userId: 5, fullName: 'Omar Left', jobTitle: null, active: false, completed: 0, onTime: 0, late: 0, onTimeRate: null, averageCompletionDays: null, openTasks: 1, overdueTasks: 0, trackedSeconds: 0 },
  ],
}

const QUERY = { from: '2026-11-19', to: '2026-12-18', tz: 'Asia/Kolkata', projectId: undefined }

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 11, 18, 10, 0) })
  vi.mocked(fetchProjectReport).mockReset()
  vi.mocked(downloadReport).mockReset()
  vi.mocked(downloadAudit).mockReset()
  vi.mocked(fetchProductivityReport).mockReset().mockResolvedValue(productivity)
  vi.mocked(fetchTimeReport).mockReset().mockResolvedValue(timeReport)
  vi.mocked(saveFile).mockReset()
  vi.mocked(listProjects).mockResolvedValue({ content: [testProject(1, { name: 'Website relaunch' })], page: 0, size: 100, totalElements: 1, totalPages: 1 })
})
afterEach(() => vi.useRealTimers())

describe('ReportsPage', () => {
  it('previews the project summary for the period', async () => {
    vi.mocked(fetchProjectReport).mockResolvedValue(report)
    renderApp('/reports', 'PROJECT_MANAGER')

    const totals = await screen.findByRole('list', { name: 'Report totals' })
    expect(within(totals).getByText('Tasks created').closest('li')).toHaveTextContent('6')
    const table = screen.getByRole('table', { name: 'Project summary' })
    expect(within(table).getAllByRole('row')).toHaveLength(3)
    expect(within(table).getByText('Billing').closest('tr')).toHaveTextContent('No tasks')
    expect(fetchProjectReport).toHaveBeenCalledWith(QUERY)
  })

  it('downloads a CSV for the same filters', async () => {
    vi.mocked(fetchProjectReport).mockResolvedValue(report)
    const blob = new Blob(['csv'])
    vi.mocked(downloadReport).mockResolvedValue({ filename: 'taskflow-tasks_2026-12-12_2026-12-18.csv', blob })
    renderApp('/reports?period=7d&project=1', 'ADMIN')

    await userEvent.click(await screen.findByRole('button', { name: 'Download task list (CSV)' }))

    await waitFor(() => expect(saveFile).toHaveBeenCalledWith(blob, 'taskflow-tasks_2026-12-12_2026-12-18.csv'))
    expect(downloadReport).toHaveBeenCalledWith('tasks', 'csv', { from: '2026-12-12', to: '2026-12-18', tz: 'Asia/Kolkata', projectId: 1 })
  })

  it('offers every report as Excel and PDF, and the audit history to administrators only', async () => {
    vi.mocked(fetchProjectReport).mockResolvedValue(report)
    const blob = new Blob(['PK'])
    vi.mocked(downloadReport).mockResolvedValue({ filename: 'report.xlsx', blob })
    vi.mocked(downloadAudit).mockResolvedValue({ filename: 'taskflow-audit.pdf', blob })
    const { unmount } = renderApp('/reports?period=7d&project=1', 'ADMIN')

    await screen.findByRole('button', { name: 'Download audit history (Excel)' })
    for (const name of ['project summary', 'task list', 'employee productivity', 'workload', 'recorded time', 'overdue tasks']) {
      expect(screen.getByRole('button', { name: `Download ${name} (Excel)` })).toBeInTheDocument()
      expect(screen.getByRole('button', { name: `Download ${name} (PDF)` })).toBeInTheDocument()
    }
    expect(screen.getAllByRole('button', { name: /\(CSV\)/ })).toHaveLength(2)

    await userEvent.click(screen.getByRole('button', { name: 'Download workload (Excel)' }))
    await waitFor(() => expect(saveFile).toHaveBeenCalledWith(blob, 'report.xlsx'))
    const query = { from: '2026-12-12', to: '2026-12-18', tz: 'Asia/Kolkata', projectId: 1 }
    expect(downloadReport).toHaveBeenCalledWith('workload', 'xlsx', query)

    await userEvent.click(screen.getByRole('button', { name: 'Download audit history (PDF)' }))
    await waitFor(() => expect(saveFile).toHaveBeenCalledWith(blob, 'taskflow-audit.pdf'))
    // Whole days where the person is.
    const filter = { from: new Date(2026, 11, 12).toISOString(), to: new Date(2026, 11, 19).toISOString(), projectId: 1 }
    expect(downloadAudit).toHaveBeenCalledWith('pdf', filter, 'Asia/Kolkata')
    unmount()

    renderApp('/reports', 'PROJECT_MANAGER')
    await screen.findByRole('button', { name: 'Download task list (Excel)' })
    expect(screen.queryByRole('button', { name: /audit history/i })).not.toBeInTheDocument()
  })

  it('shows what each person completed', async () => {
    vi.mocked(fetchProjectReport).mockResolvedValue(report)
    vi.mocked(fetchProductivityReport).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'The server encountered an error.'))
    renderApp('/reports', 'PROJECT_MANAGER')

    const card = await screen.findByRole('region', { name: 'Employee productivity' })
    expect(await within(card).findByText("We couldn't load the productivity report")).toBeInTheDocument()
    await userEvent.click(within(card).getByRole('button', { name: 'Try again' }))

    const table = await within(card).findByRole('table', { name: 'Employee productivity' })
    expect(fetchProductivityReport).toHaveBeenCalledWith(QUERY)
    expect(card).toHaveTextContent('5 tasks completed · 1 without an assignee · 2.5 days on average · 75% on time')
    expect(within(table).getByRole('row', { name: /nila employee/i })).toHaveTextContent('Designer475% (3 of 4)2.3622 h 30 min')
    expect(within(table).getByRole('row', { name: /omar left/i })).toHaveTextContent('Inactive0––10–')
  })

  it('shows why a download failed', async () => {
    vi.mocked(fetchProjectReport).mockResolvedValue(report)
    vi.mocked(downloadReport).mockRejectedValue(
      new ApiError(400, 'BAD_REQUEST', 'More than 10000 tasks match. Choose a shorter period or a single project.'),
    )
    renderApp('/reports', 'PROJECT_MANAGER')

    await userEvent.click(await screen.findByRole('button', { name: 'Download task list (CSV)' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('More than 10000 tasks match.')
    expect(saveFile).not.toHaveBeenCalled()
    expect(screen.getByRole('button', { name: 'Download task list (CSV)' })).toBeEnabled()
  })

  it('shows recorded time by project, person and task, compared with the estimates', async () => {
    vi.mocked(fetchProjectReport).mockResolvedValue(report)
    renderApp('/reports', 'PROJECT_MANAGER')

    const card = await screen.findByRole('region', { name: 'Recorded time' })
    const tasks = await within(card).findByRole('table', { name: 'Time by task' })
    expect(fetchTimeReport).toHaveBeenCalledWith(QUERY)
    expect(card).toHaveTextContent('3 h 30 min in the period')
    expect(within(card).getByRole('table', { name: 'Time by project' })).toHaveTextContent('Website relaunch23 h 30 min')
    expect(within(card).getByRole('table', { name: 'Time by person' })).toHaveTextContent('Nila Employee22 h 30 min')
    // Against the estimate counts all time, not only the period's.
    expect(within(tasks).getByRole('row', { name: /build login page/i })).toHaveTextContent('2 h2 h 30 min2 h30 min over')
    expect(within(tasks).getByRole('row', { name: /write docs/i })).toHaveTextContent('30 min left')
    expect(within(tasks).getByRole('row', { name: /fix typo/i })).toHaveTextContent('None–')
  })

  it('says when nobody recorded time, and shows the rest of the report if the time cannot be loaded', async () => {
    vi.mocked(fetchProjectReport).mockResolvedValue(report)
    vi.mocked(fetchTimeReport)
      .mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'The server encountered an error.'))
      .mockResolvedValueOnce({ ...timeReport, trackedSeconds: 0, projects: [], people: [], tasks: [] })
    renderApp('/reports', 'ADMIN')

    expect(await screen.findByText("We couldn't load the recorded time")).toBeInTheDocument()
    expect(await screen.findByRole('table', { name: 'Project summary' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('No time recorded in this period')).toBeInTheDocument()
  })

  it('is not available to employees', async () => {
    renderApp('/reports', 'EMPLOYEE')
    expect(await screen.findByText("You don't have access to this page")).toBeInTheDocument()
    const nav = screen.getByRole('navigation', { name: 'Main' })
    expect(within(nav).queryByRole('link', { name: /reports/i })).not.toBeInTheDocument()
    expect(fetchProjectReport).not.toHaveBeenCalled()
  })

  it('shows an error state with retry', async () => {
    vi.mocked(fetchProjectReport).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'The server encountered an error.'))
    vi.mocked(fetchProjectReport).mockResolvedValueOnce(report)
    renderApp('/reports', 'ADMIN')

    expect(await screen.findByText("We couldn't load the report")).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('table', { name: 'Project summary' })).toBeInTheDocument()
  })
})
