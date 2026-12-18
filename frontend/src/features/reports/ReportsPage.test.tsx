import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjects } from '../../api/projects'
import { downloadReport, fetchProjectReport } from '../../api/reports'
import type { ProjectReport } from '../../api/types'
import { testProject, testProjectRow } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import { saveFile } from '../../utils/saveFile'
import './ReportsPage'

vi.mock('../../api/reports', () => ({ fetchProjectReport: vi.fn(), downloadReport: vi.fn() }))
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

const QUERY = { from: '2026-11-19', to: '2026-12-18', tz: 'Asia/Kolkata', projectId: undefined }

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 11, 18, 10, 0) })
  vi.mocked(fetchProjectReport).mockReset()
  vi.mocked(downloadReport).mockReset()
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
    expect(downloadReport).toHaveBeenCalledWith('tasks', { from: '2026-12-12', to: '2026-12-18', tz: 'Asia/Kolkata', projectId: 1 })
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
