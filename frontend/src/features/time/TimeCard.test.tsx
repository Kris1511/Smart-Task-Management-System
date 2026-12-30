import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { getTask, listTaskComments, listTaskHistory } from '../../api/tasks'
import {
  addTimeEntry,
  deleteTimeEntry,
  getRunningTimer,
  getTaskTime,
  startTimer,
  stopTimer,
  updateTimeEntry,
} from '../../api/timeTracking'
import type { TaskTime, TimeEntry } from '../../api/types'
import { testTask, testTimeEntry } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import '../tasks/TaskDetailPage'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({ listTasks: vi.fn(), getTask: vi.fn(), listTaskComments: vi.fn(), listTaskHistory: vi.fn() }))

const TASK = testTask(7, { title: 'Build login page', estimatedMinutes: 120 })
const ENTRY = testTimeEntry(1)
const taskTime = (overrides: Partial<TaskTime> = {}): TaskTime => ({ estimatedMinutes: 120, trackedSeconds: 5400, entries: [ENTRY], canTrack: true, ...overrides })
const running = (overrides: Partial<TimeEntry> = {}) =>
  testTimeEntry(50, { startedAt: new Date(Date.now() - 65_000).toISOString(), endedAt: null, seconds: null, canEdit: false, ...overrides })
const OTHER_TASK = { id: 8, title: 'Write docs', project: { id: 1, name: 'Website relaunch' } }

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getTask).mockResolvedValue(TASK)
  vi.mocked(listTaskComments).mockResolvedValue([])
  vi.mocked(listTaskHistory).mockResolvedValue([])
  vi.mocked(getTaskTime).mockReset().mockResolvedValue(taskTime())
  vi.mocked(getRunningTimer).mockReset().mockResolvedValue(null)
  for (const mock of [startTimer, stopTimer, addTimeEntry, updateTimeEntry]) vi.mocked(mock).mockReset()
  vi.mocked(deleteTimeEntry).mockReset()
})

const region = () => screen.findByRole('region', { name: 'Time' })
const local = (iso: string) => {
  const d = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}
const setDateTime = async (input: HTMLElement, value: string) => {
  await userEvent.clear(input)
  await userEvent.type(input, value)
}

describe('TimeCard', () => {
  it('compares the recorded time with the estimate', async () => {
    renderApp('/tasks/7', 'EMPLOYEE')
    const card = await region()
    expect(await within(card).findByText(/of 2 h estimated/)).toHaveTextContent('1 h 30 min of 2 h estimated')
    expect(within(card).getByRole('progressbar')).toHaveAttribute('aria-valuetext', '75% of the estimate')
    expect(within(card).getByRole('list', { name: 'Time entries' })).toHaveTextContent('Test Employee')
  })

  it('says how far a task is over its estimate', async () => {
    vi.mocked(getTaskTime).mockResolvedValue(taskTime({ trackedSeconds: 10_800 }))
    renderApp('/tasks/7', 'EMPLOYEE')
    expect(await within(await region()).findByText('1 h over the estimate')).toBeInTheDocument()
  })

  it('shows only the total to people who may not record time here', async () => {
    vi.mocked(getTaskTime).mockResolvedValue(taskTime({ entries: [], canTrack: false }))
    renderApp('/tasks/7', 'EMPLOYEE')
    const card = await region()
    expect(await within(card).findByText('You have not recorded time here yet.')).toBeInTheDocument()
    expect(within(card).queryByRole('button')).not.toBeInTheDocument()
  })

  it('starts the timer, shows it in the header, and stops it there', async () => {
    vi.mocked(startTimer).mockImplementation(async () => {
      vi.mocked(getRunningTimer).mockResolvedValue(running())
      return running()
    })
    vi.mocked(stopTimer).mockImplementation(async () => {
      vi.mocked(getRunningTimer).mockResolvedValue(null)
      return testTimeEntry(50, { seconds: 1500 })
    })
    renderApp('/tasks/7', 'EMPLOYEE')
    const card = await region()
    await userEvent.click(await within(card).findByRole('button', { name: 'Start timer' }))
    expect(startTimer).toHaveBeenCalledExactlyOnceWith(7)

    const header = await screen.findByRole('group', { name: 'Running timer' })
    expect(within(header).getByRole('timer')).toHaveTextContent(/^0:01:\d\d$/)
    expect(within(header).getByRole('link')).toHaveAttribute('href', '/tasks/7')
    expect(within(card).getByRole('button', { name: 'Stop timer' })).toBeInTheDocument()

    await userEvent.click(within(header).getByRole('button', { name: 'Stop the timer' }))
    expect(await screen.findByText('25 min recorded on “Build login page”.')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('group', { name: 'Running timer' })).not.toBeInTheDocument())
    expect(within(card).getByRole('button', { name: 'Start timer' })).toBeInTheDocument()
  })

  it('asks before moving a timer that runs on another task', async () => {
    vi.mocked(getRunningTimer).mockResolvedValue(running({ task: OTHER_TASK }))
    vi.mocked(stopTimer).mockResolvedValue(testTimeEntry(50, { task: OTHER_TASK }))
    vi.mocked(startTimer).mockImplementation(async () => {
      expect(stopTimer).toHaveBeenCalledOnce() // first stopped there, then started here
      vi.mocked(getRunningTimer).mockResolvedValue(running())
      return running()
    })
    renderApp('/tasks/7', 'EMPLOYEE')
    const card = await region()
    await screen.findByRole('group', { name: 'Running timer' })
    await userEvent.click(await within(card).findByRole('button', { name: 'Start timer' }))
    const question = await screen.findByRole('dialog', { name: 'Switch the timer to this task?' })
    expect(question).toHaveTextContent('running on “Write docs”')
    expect(startTimer).not.toHaveBeenCalled()

    await userEvent.click(within(question).getByRole('button', { name: 'Stop and start here' }))
    expect(await within(card).findByRole('button', { name: 'Stop timer' })).toBeInTheDocument()
    expect(startTimer).toHaveBeenCalledExactlyOnceWith(7)
  })

  it('loads the timer again when it turns out to run already, e.g. started on the phone', async () => {
    vi.mocked(startTimer).mockImplementation(async () => {
      vi.mocked(getRunningTimer).mockResolvedValue(running({ task: OTHER_TASK }))
      throw new ApiError(409, 'CONFLICT', 'Your timer is already running. Stop it first.')
    })
    renderApp('/tasks/7', 'EMPLOYEE')
    const card = await region()
    await userEvent.click(await within(card).findByRole('button', { name: 'Start timer' }))
    expect(await within(card).findByRole('alert')).toHaveTextContent('Your timer is already running.')
    expect(await screen.findByRole('group', { name: 'Running timer' })).toHaveTextContent('Write docs')
  })

  it('adds time by hand and shows what is wrong with it', async () => {
    vi.mocked(addTimeEntry)
      .mockRejectedValueOnce(new ApiError(400, 'VALIDATION_ERROR', 'Invalid.', { endedAt: 'Time can only be recorded once it has passed.' }))
      .mockRejectedValueOnce(new ApiError(409, 'CONFLICT', 'You already recorded time in this period. Your entries cannot overlap.'))
      .mockResolvedValueOnce(testTimeEntry(2))
    renderApp('/tasks/7', 'EMPLOYEE')
    await userEvent.click(await within(await region()).findByRole('button', { name: 'Add time' }))
    const dialog = await screen.findByRole('dialog', { name: 'Add time' })
    const save = within(dialog).getByRole('button', { name: 'Add time' })
    await setDateTime(within(dialog).getByLabelText(/started/i), '2026-12-15T10:00')
    await setDateTime(within(dialog).getByLabelText(/stopped/i), '2026-12-15T09:00')
    await userEvent.click(save)
    expect(within(dialog).getByText('The end must be after the start.')).toBeInTheDocument()
    expect(addTimeEntry).not.toHaveBeenCalled()

    await setDateTime(within(dialog).getByLabelText(/stopped/i), '2026-12-15T11:30')
    await userEvent.type(within(dialog).getByRole('textbox', { name: /note/i }), ' Pairing ')
    await userEvent.click(save)
    expect(await within(dialog).findByText('Time can only be recorded once it has passed.')).toBeInTheDocument()
    await userEvent.click(save)
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Your entries cannot overlap.')
    await userEvent.click(save)

    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Add time' })).not.toBeInTheDocument())
    expect(addTimeEntry).toHaveBeenLastCalledWith(7, {
      startedAt: new Date(2026, 11, 15, 10, 0).toISOString(),
      endedAt: new Date(2026, 11, 15, 11, 30).toISOString(),
      note: 'Pairing',
    })
  })

  it('edits an entry without losing the seconds of a time that was not touched', async () => {
    const entry = testTimeEntry(1, { startedAt: '2026-12-16T04:00:37Z', endedAt: '2026-12-16T05:30:12Z' })
    vi.mocked(getTaskTime).mockResolvedValue(taskTime({ entries: [entry] }))
    vi.mocked(updateTimeEntry).mockResolvedValue(entry)
    renderApp('/tasks/7', 'EMPLOYEE')
    await userEvent.click(await within(await region()).findByRole('button', { name: /^edit entry/i }))
    const dialog = await screen.findByRole('dialog', { name: 'Edit time' })
    expect(within(dialog).getByLabelText(/started/i)).toHaveValue(local(entry.startedAt))
    await userEvent.type(within(dialog).getByRole('textbox', { name: /note/i }), 'Review')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(updateTimeEntry).toHaveBeenCalledWith(1, { startedAt: '2026-12-16T04:00:37Z', endedAt: '2026-12-16T05:30:12Z', note: 'Review' }))
  })

  it('deletes an entry after asking, and lets a manager delete but not rewrite the time of others', async () => {
    const others = testTimeEntry(3, { person: { id: 9, fullName: 'Kabir Employee' }, canEdit: false })
    vi.mocked(getTaskTime).mockResolvedValue(taskTime({ entries: [others] }))
    vi.mocked(deleteTimeEntry).mockResolvedValue()
    renderApp('/tasks/7', 'PROJECT_MANAGER')
    const card = await region()
    const entries = await within(card).findByRole('list', { name: 'Time entries' })
    expect(within(entries).queryByRole('button', { name: /^edit/i })).not.toBeInTheDocument()
    await userEvent.click(within(entries).getByRole('button', { name: /^delete entry/i }))
    const question = await screen.findByRole('dialog', { name: 'Delete this time entry?' })
    expect(question).toHaveTextContent('Kabir Employee')
    vi.mocked(getTaskTime).mockResolvedValue(taskTime({ entries: [], trackedSeconds: 0 }))
    await userEvent.click(within(question).getByRole('button', { name: 'Delete' }))
    expect(deleteTimeEntry).toHaveBeenCalledWith(3)
    expect(await within(card).findByText('No time recorded yet.')).toBeInTheDocument()
  })

  it('shows the newest entries first and the rest on demand', async () => {
    vi.mocked(getTaskTime).mockResolvedValue(taskTime({ entries: [1, 2, 3, 4, 5, 6, 7].map((id) => testTimeEntry(id, { note: `Entry ${id}` })) }))
    renderApp('/tasks/7', 'EMPLOYEE')
    const card = await region()
    expect(await within(card).findByText('Entry 5')).toBeInTheDocument()
    expect(within(card).queryByText('Entry 6')).not.toBeInTheDocument()
    await userEvent.click(within(card).getByRole('button', { name: 'Show all 7' }))
    expect(within(card).getByText('Entry 7')).toBeInTheDocument()
  })
})
