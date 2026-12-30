import { createEvent, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjects } from '../../api/projects'
import { changeTaskStatus, listTasks } from '../../api/tasks'
import { listTeam } from '../../api/team'
import type { Task, TaskStatus } from '../../api/types'
import { testMember, testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import './TasksPage'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({ listTasks: vi.fn(), changeTaskStatus: vi.fn() }))

const LOGIN = testTask(11, { title: 'Build login page', status: 'IN_PROGRESS' })
const DOCS = testTask(12, { title: 'Write docs', canChangeStatus: false, canEdit: false })
const WAITING = new ApiError(409, 'WAITING_FOR_TASKS', 'This task cannot be done yet: it waits for “Design”.')

/** What the "server" holds; the board is loaded from it again after each change. */
let stored: Task[]
const store = (id: number, status: TaskStatus) => {
  stored = stored.map((t) => {
    if (t.id !== id) return t
    const { allowedStatuses: _before, ...rest } = t
    return testTask(id, { ...rest, status })
  })
  return stored.find((t) => t.id === id)!
}

beforeEach(() => {
  vi.clearAllMocks()
  stored = [LOGIN, DOCS]
  vi.mocked(listTasks).mockImplementation(() =>
    Promise.resolve({ content: stored, page: 0, size: 100, totalElements: stored.length, totalPages: 1 }),
  )
  vi.mocked(listProjects).mockResolvedValue({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 })
  vi.mocked(changeTaskStatus).mockReset()
})
afterEach(() => vi.useRealTimers())

const column = (name: RegExp) => screen.getByRole('region', { name })
const card = (title: string) => screen.getByRole('link', { name: title }).closest('li')!

/** Drags like a browser: a column that does not accept the card (its `dragover` is not cancelled) gets no drop. */
function drag(title: string, to: RegExp) {
  const dataTransfer = { setData: vi.fn(), effectAllowed: '', dropEffect: '' }
  fireEvent.dragStart(card(title), { dataTransfer })
  const target = column(to)
  const over = createEvent.dragOver(target, { dataTransfer })
  fireEvent(target, over)
  if (over.defaultPrevented) fireEvent.drop(target, { dataTransfer })
  fireEvent.dragEnd(card(title), { dataTransfer })
  return over.defaultPrevented
}

describe('TaskBoard', () => {
  it('moves a dragged card at once and saves the new status', async () => {
    let answer!: (task: Task) => void
    vi.mocked(changeTaskStatus).mockReturnValue(new Promise((resolve) => (answer = resolve)))
    renderApp('/tasks?view=board', 'PROJECT_MANAGER')
    await screen.findByRole('link', { name: 'Build login page' })

    expect(drag('Build login page', /^In review/)).toBe(true)
    // Before the server has answered:
    expect(within(column(/^In review \(1\)/)).getByRole('link', { name: 'Build login page' })).toBeInTheDocument()
    expect(card('Build login page')).toHaveAttribute('aria-busy', 'true')
    expect(card('Build login page')).not.toHaveAttribute('draggable')
    await waitFor(() => expect(changeTaskStatus).toHaveBeenCalledExactlyOnceWith(11, 'IN_REVIEW'))

    answer(store(11, 'IN_REVIEW'))
    expect(await screen.findByText('“Build login page” moved to In review.')).toBeInTheDocument()
    await waitFor(() => expect(card('Build login page')).not.toHaveAttribute('aria-busy'))
    expect(within(column(/^In review \(1\)/)).getByRole('link', { name: 'Build login page' })).toBeInTheDocument()
  })

  it('puts the card back and says why when the server refuses', async () => {
    vi.mocked(changeTaskStatus).mockRejectedValue(new ApiError(409, 'CONFLICT', 'This project is archived.'))
    renderApp('/tasks?view=board', 'PROJECT_MANAGER')
    await screen.findByRole('link', { name: 'Build login page' })
    drag('Build login page', /^To do/)

    expect(await screen.findByRole('alert')).toHaveTextContent('“Build login page” was not moved. This project is archived.')
    await waitFor(() => expect(within(column(/^In progress \(1\)/)).getByRole('link', { name: 'Build login page' })).toBeInTheDocument())
  })

  it('accepts a card only where the server allows it, and lets nobody drag a card they may not change', async () => {
    stored = [testTask(11, { title: 'Stuck', status: 'BLOCKED' }), DOCS]
    renderApp('/tasks?view=board', 'EMPLOYEE')
    await screen.findByRole('link', { name: 'Stuck' })

    expect(drag('Stuck', /^Done/)).toBe(false)
    expect(drag('Stuck', /^Blocked/)).toBe(false) // where it is already
    expect(changeTaskStatus).not.toHaveBeenCalled()
    expect(card('Write docs')).not.toHaveAttribute('draggable')
    expect(drag('Write docs', /^Done/)).toBe(false)
    // The menu on the card offers the same choices.
    const options = within(screen.getByRole('combobox', { name: 'Status of Stuck' })).getAllByRole('option')
    expect(options.map((o) => o.textContent)).toEqual(['To do', 'In progress', 'In review', 'Blocked'])
  })

  it('lets go of a card that somebody else moves while it is dragged', async () => {
    const { queryClient } = renderApp('/tasks?view=board', 'PROJECT_MANAGER')
    await screen.findByRole('link', { name: 'Build login page' })
    const dataTransfer = { setData: vi.fn(), effectAllowed: '', dropEffect: '' }
    const accepts = () => {
      const over = createEvent.dragOver(column(/^In review/), { dataTransfer })
      fireEvent(column(/^In review/), over)
      return over.defaultPrevented
    }
    fireEvent.dragStart(card('Build login page'), { dataTransfer })
    expect(accepts()).toBe(true)

    store(11, 'DONE')
    await queryClient.invalidateQueries() // what a live message does
    await waitFor(() => expect(within(column(/^Done \(1\)/)).getByRole('link', { name: 'Build login page' })).toBeInTheDocument())
    expect(accepts()).toBe(false)
    fireEvent.drop(column(/^In review/), { dataTransfer })
    expect(changeTaskStatus).not.toHaveBeenCalled()
  })

  it('asks a manager whether to complete a task that still waits for others', async () => {
    vi.mocked(changeTaskStatus)
      .mockRejectedValueOnce(WAITING)
      .mockImplementationOnce(async () => store(11, 'DONE'))
    renderApp('/tasks?view=board', 'PROJECT_MANAGER')
    await screen.findByRole('link', { name: 'Build login page' })
    drag('Build login page', /^Done/)

    const question = await screen.findByRole('dialog', { name: 'Complete it anyway?' })
    expect(question).toHaveTextContent('it waits for “Design”')
    expect(within(column(/^In progress \(1\)/)).getByRole('link', { name: 'Build login page' })).toBeInTheDocument()

    await userEvent.click(within(question).getByRole('button', { name: 'Complete anyway' }))
    expect(changeTaskStatus).toHaveBeenLastCalledWith(11, 'DONE', true)
    expect(await screen.findByRole('region', { name: 'Done (1)' })).toHaveTextContent('Build login page')
    expect(screen.queryByRole('dialog', { name: 'Complete it anyway?' })).not.toBeInTheDocument()
  })

  it('only tells an employee that the task still waits', async () => {
    stored = [{ ...LOGIN, canEdit: false }]
    vi.mocked(changeTaskStatus).mockRejectedValue(WAITING)
    renderApp('/tasks?view=board', 'EMPLOYEE')
    await screen.findByRole('link', { name: 'Build login page' })
    drag('Build login page', /^Done/)
    expect(await screen.findByRole('alert')).toHaveTextContent('it waits for “Design”')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('marks cards that wait for others and cards of recurring tasks', async () => {
    stored = [testTask(1, { title: 'One', openDependencies: 1, recurringTaskId: 5 }), testTask(2, { title: 'Two', openDependencies: 2 })]
    renderApp('/tasks?view=board', 'EMPLOYEE')
    await screen.findByRole('link', { name: 'One' })
    expect(card('One')).toHaveTextContent('Waits for 1 task')
    expect(within(card('One')).getByText('Recurring task')).toBeInTheDocument()
    expect(card('Two')).toHaveTextContent('Waits for 2 tasks')
    expect(within(card('Two')).queryByText('Recurring task')).not.toBeInTheDocument()
  })

  it('reloads the board every 30 seconds, but not the list', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    renderApp('/tasks?view=board', 'EMPLOYEE')
    await screen.findByRole('link', { name: 'Build login page' })
    stored = [...stored, testTask(13, { title: 'Added by a colleague' })]
    await vi.advanceTimersByTimeAsync(31_000)
    expect(await screen.findByRole('link', { name: 'Added by a colleague' })).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'List' }))
    await screen.findByRole('table', { name: 'Tasks' })
    const calls = vi.mocked(listTasks).mock.calls.length
    await vi.advanceTimersByTimeAsync(65_000)
    expect(listTasks).toHaveBeenCalledTimes(calls)
  })

  it('filters by a person from the projects one can see', async () => {
    vi.mocked(listTeam).mockResolvedValue({
      content: [testMember(2, { fullName: 'Test Manager' }), testMember(3, { fullName: 'Nila Employee' }), testMember(4, { fullName: 'Gone Employee', active: false })],
      page: 0,
      size: 100,
      totalElements: 3,
      totalPages: 1,
    })
    const { router } = renderApp('/tasks?view=board&projectId=1', 'PROJECT_MANAGER')
    const assignee = await screen.findByRole('combobox', { name: /assignee/i })
    await within(assignee).findByRole('option', { name: 'Nila Employee' })
    // The manager themselves is "Me".
    expect(within(assignee).getAllByRole('option').map((o) => o.textContent)).toEqual(['Anyone', 'Me', 'Unassigned', 'Nila Employee', 'Gone Employee (inactive)'])
    expect(listTeam).toHaveBeenCalledWith({ page: 0, size: 100, sort: 'name,asc', projectId: 1 })

    await userEvent.selectOptions(assignee, 'Nila Employee')
    await waitFor(() => expect(vi.mocked(listTasks).mock.lastCall?.[0]).toMatchObject({ projectId: 1, assignee: '3' }))
    expect(new URLSearchParams(router.state.location.search).get('assignee')).toBe('3')
  })
})
