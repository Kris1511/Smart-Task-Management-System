import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjectMembers, listProjects } from '../../api/projects'
import { changeRecurringTaskState, createRecurringTask, listRecurringTasks, updateRecurringTask } from '../../api/recurringTasks'
import type { RecurringTask } from '../../api/types'
import { testProject, testRecurringTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import './RecurringTasksPage'
import { describeSchedule } from './schedule'

vi.mock('../../api/dashboard', () => ({ fetchDashboardSummary: vi.fn(), browserTimeZone: () => 'Asia/Kolkata' }))
vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({ listTasks: vi.fn() }))
vi.mock('../../api/recurringTasks', () => ({
  listRecurringTasks: vi.fn(),
  createRecurringTask: vi.fn(),
  updateRecurringTask: vi.fn(),
  changeRecurringTaskState: vi.fn(),
}))

const page = (content: RecurringTask[]) => ({ content, page: 0, size: 20, totalElements: content.length, totalPages: 1 })
const REPORT = testRecurringTask(1, { title: 'Weekly report', version: 3 })
const BACKUP = testRecurringTask(2, {
  title: 'Test the backup',
  frequency: 'MONTHLY',
  interval: 3,
  startDate: '2026-10-31',
  endDate: '2027-12-31',
  status: 'PAUSED',
  nextDate: null,
  assignee: { id: 3, fullName: 'Nila Employee' },
})

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 11, 30, 10, 0) })
  vi.mocked(listRecurringTasks).mockReset().mockResolvedValue(page([REPORT, BACKUP]))
  vi.mocked(createRecurringTask).mockReset()
  vi.mocked(updateRecurringTask).mockReset()
  vi.mocked(changeRecurringTaskState).mockReset()
  vi.mocked(listProjects).mockResolvedValue({ content: [testProject(1, { name: 'Website relaunch' }), testProject(2, { canManage: false })], page: 0, size: 100, totalElements: 2, totalPages: 1 })
  vi.mocked(listProjectMembers).mockResolvedValue([
    { userId: 3, fullName: 'Nila Employee', email: 'n@test.local', jobTitle: null, role: 'EMPLOYEE', active: true, projectRole: 'MEMBER', joinedAt: '2026-12-01T09:00:00Z' },
  ])
})
afterEach(() => vi.useRealTimers())

describe('describeSchedule', () => {
  it.each([
    ['DAILY', 1, '2027-01-04', 'Every day'],
    ['DAILY', 3, '2027-01-04', 'Every 3 days'],
    ['WEEKLY', 1, '2027-01-04', 'Every week on Monday'],
    ['WEEKLY', 2, '2027-01-05', 'Every 2 weeks on Tuesday'],
    ['MONTHLY', 1, '2027-01-15', 'Every month on day 15'],
    ['MONTHLY', 3, '2027-01-31', 'Every 3 months on day 31 (or the last day of a shorter month)'],
  ] as const)('%s × %i from %s: %s', (frequency, interval, startDate, text) =>
    expect(describeSchedule({ frequency, interval, startDate })).toBe(text),
  )
})

describe('RecurringTasksPage', () => {
  it('lists the rules with their schedule and next date', async () => {
    renderApp('/tasks/recurring', 'PROJECT_MANAGER')
    const table = await screen.findByRole('table', { name: 'Recurring tasks' })
    const report = within(table).getByRole('row', { name: /weekly report/i })
    expect(report).toHaveTextContent('Every week on Monday')
    expect(report).toHaveTextContent('4 Jan 2027')
    expect(report).toHaveTextContent('Active')
    const backup = within(table).getByRole('row', { name: /test the backup/i })
    expect(backup).toHaveTextContent('Every 3 months on day 31')
    expect(backup).toHaveTextContent('Until 31 Dec 2027')
    expect(backup).toHaveTextContent('Paused')
    expect(backup).toHaveTextContent('Nila Employee')
    expect(listRecurringTasks).toHaveBeenCalledWith({ projectId: undefined, includeEnded: undefined, page: 0, size: 20 })
  })

  it('lets members look but not change anything', async () => {
    vi.mocked(listRecurringTasks).mockResolvedValue(page([{ ...REPORT, canEdit: false }]))
    renderApp('/tasks/recurring', 'EMPLOYEE')
    const table = await screen.findByRole('table', { name: 'Recurring tasks' })
    expect(within(table).queryByRole('button')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /new recurring task/i })).not.toBeInTheDocument()
  })

  it('creates a rule with a custom interval, after checking the fields', async () => {
    vi.mocked(createRecurringTask).mockResolvedValue(testRecurringTask(9, { title: 'Clean up' }))
    renderApp('/tasks/recurring', 'PROJECT_MANAGER')
    await userEvent.click(await screen.findByRole('button', { name: /new recurring task/i }))
    const dialog = await screen.findByRole('dialog', { name: 'New recurring task' })
    const field = (name: RegExp) => within(dialog).getByLabelText(name)
    expect(within(field(/^project/i)).queryByRole('option', { name: 'Project 2' })).not.toBeInTheDocument()

    await userEvent.selectOptions(field(/^repeats/i), 'CUSTOM')
    await userEvent.clear(field(/^every/i))
    await userEvent.type(field(/^every/i), '0')
    await userEvent.clear(field(/^first date/i))
    await userEvent.type(field(/^first date/i), '2026-12-29')
    await userEvent.type(field(/^last date/i), '2026-12-01')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create recurring task' }))
    for (const message of [
      'Choose a project.',
      'Title is required.',
      'Enter a whole number from 1 to 365.',
      'The first date cannot be in the past.',
      'The last date cannot be before the first one.',
    ]) {
      expect(within(dialog).getByText(message)).toBeInTheDocument()
    }
    expect(createRecurringTask).not.toHaveBeenCalled()

    await userEvent.selectOptions(field(/^project/i), '1')
    await userEvent.type(field(/^title/i), 'Clean up')
    await userEvent.clear(field(/^every/i))
    await userEvent.type(field(/^every/i), '10')
    await userEvent.selectOptions(field(/^unit/i), 'DAILY')
    await userEvent.clear(field(/^first date/i))
    await userEvent.type(field(/^first date/i), '2027-01-04')
    await userEvent.clear(field(/^last date/i))
    await userEvent.type(field(/^estimate/i), '0.5')
    await userEvent.clear(field(/^create the task/i))
    await userEvent.type(field(/^create the task/i), '2')
    await within(field(/^assignee/i)).findByRole('option', { name: 'Nila Employee' })
    await userEvent.selectOptions(field(/^assignee/i), '3')
    expect(within(dialog).getByText('Every 10 days. Time zone: Asia/Kolkata.')).toBeInTheDocument()
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create recurring task' }))

    expect(await screen.findByText('“Clean up” was created. Next due date: 4 Jan 2027.')).toBeInTheDocument()
    expect(createRecurringTask).toHaveBeenCalledExactlyOnceWith({
      projectId: 1,
      title: 'Clean up',
      description: null,
      assigneeUserId: 3,
      priority: 'MEDIUM',
      estimatedMinutes: 30,
      frequency: 'DAILY',
      interval: 10,
      startDate: '2027-01-04',
      endDate: null,
      timeZone: 'Asia/Kolkata',
      createDaysBefore: 2,
      version: undefined,
    })
  })

  it('changes a rule in its own time zone and shows errors of the server at the field', async () => {
    vi.mocked(listRecurringTasks).mockResolvedValue(page([{ ...BACKUP, timeZone: 'Europe/London', status: 'ACTIVE' }]))
    vi.mocked(updateRecurringTask).mockRejectedValue(
      new ApiError(400, 'VALIDATION_ERROR', 'No date is left before the end date.', { endDate: 'No date is left before the end date.' }),
    )
    renderApp('/tasks/recurring', 'PROJECT_MANAGER')
    await userEvent.click(await screen.findByRole('button', { name: 'Edit Test the backup' }))
    const dialog = await screen.findByRole('dialog', { name: 'Edit recurring task' })
    expect(within(dialog).getByLabelText(/^every/i)).toHaveValue(3)
    // The first date lies in the past, which is fine for a rule that already runs.
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save changes' }))
    expect(await within(dialog).findByText('No date is left before the end date.')).toBeInTheDocument()
    expect(vi.mocked(updateRecurringTask).mock.lastCall).toMatchObject([2, { frequency: 'MONTHLY', interval: 3, startDate: '2026-10-31', timeZone: 'Europe/London', version: 0 }])
  })

  it('pauses, resumes, and ends for good after asking', async () => {
    vi.mocked(changeRecurringTaskState)
      .mockResolvedValueOnce({ ...REPORT, status: 'PAUSED' })
      .mockRejectedValueOnce(new ApiError(400, 'VALIDATION_ERROR', 'No date is left before the end date.'))
      .mockResolvedValueOnce({ ...REPORT, status: 'ENDED' })
    renderApp('/tasks/recurring', 'PROJECT_MANAGER')
    await userEvent.click(await screen.findByRole('button', { name: 'Pause Weekly report' }))
    expect(changeRecurringTaskState).toHaveBeenLastCalledWith(1, 'pause')
    expect(await screen.findByText(/“Weekly report” is paused\./)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Resume Test the backup' }))
    expect(changeRecurringTaskState).toHaveBeenLastCalledWith(2, 'resume')
    expect(await screen.findByRole('alert')).toHaveTextContent('“Test the backup”: No date is left before the end date.')

    await userEvent.click(screen.getByRole('button', { name: 'End Weekly report' }))
    const question = await screen.findByRole('dialog', { name: 'End “Weekly report”?' })
    expect(changeRecurringTaskState).toHaveBeenCalledTimes(2)
    await userEvent.click(within(question).getByRole('button', { name: 'End it' }))
    expect(changeRecurringTaskState).toHaveBeenLastCalledWith(1, 'end')
    expect(await screen.findByText('“Weekly report” has ended.')).toBeInTheDocument()
  })

  it('filters by project and shows ended rules on request', async () => {
    vi.mocked(listRecurringTasks).mockResolvedValue(page([]))
    const { router } = renderApp('/tasks/recurring?projectId=1', 'EMPLOYEE')
    expect(await screen.findByText('No recurring tasks in this project')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('checkbox', { name: 'Show ended' }))
    await waitFor(() => expect(listRecurringTasks).toHaveBeenLastCalledWith({ projectId: 1, includeEnded: true, page: 0, size: 20 }))
    expect(router.state.location.search).toBe('?projectId=1&ended=1')
  })

  it('shows an error with a retry', async () => {
    vi.mocked(listRecurringTasks).mockReset().mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Server error.')).mockResolvedValueOnce(page([REPORT]))
    renderApp('/tasks/recurring', 'EMPLOYEE')
    expect(await screen.findByText('Could not load recurring tasks')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('Weekly report')).toBeInTheDocument()
  })
})
