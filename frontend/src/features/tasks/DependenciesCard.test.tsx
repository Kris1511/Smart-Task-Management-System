import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { addTaskDependency, getTaskDependencies, removeTaskDependency } from '../../api/dependencies'
import { getTask, listTaskComments, listTaskHistory, listTasks } from '../../api/tasks'
import type { TaskLink } from '../../api/types'
import { testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import './TaskDetailPage'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({ listTasks: vi.fn(), getTask: vi.fn(), listTaskComments: vi.fn(), listTaskHistory: vi.fn() }))

const TASK = testTask(7, { title: 'Build login page', openDependencies: 1 })
const DESIGN: TaskLink = { id: 8, title: 'Design', status: 'IN_PROGRESS', assignee: { id: 3, fullName: 'Nila Employee' }, dueAt: null }
const RELEASE: TaskLink = { id: 9, title: 'Release', status: 'TODO', assignee: null, dueAt: null }

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getTask).mockResolvedValue(TASK)
  vi.mocked(listTaskComments).mockResolvedValue([])
  vi.mocked(listTaskHistory).mockResolvedValue([])
  vi.mocked(getTaskDependencies).mockResolvedValue({ waitsFor: [DESIGN], neededBy: [RELEASE] })
  vi.mocked(addTaskDependency).mockReset()
  vi.mocked(removeTaskDependency).mockReset()
})

const region = () => screen.findByRole('region', { name: 'Dependencies' })

describe('DependenciesCard', () => {
  it('shows both directions; only project managers can change them', async () => {
    vi.mocked(getTask).mockResolvedValue({ ...TASK, canEdit: false })
    renderApp('/tasks/7', 'EMPLOYEE')
    const card = await region()
    const waitsFor = await within(card).findByRole('list', { name: 'Waits for' })
    expect(within(waitsFor).getByRole('link', { name: 'Design' })).toHaveAttribute('href', '/tasks/8')
    expect(waitsFor).toHaveTextContent('In progress')
    expect(waitsFor).toHaveTextContent('Nila Employee')
    expect(within(card).getByRole('list', { name: 'Needed by' })).toHaveTextContent('Release')
    expect(within(card).queryByRole('button')).not.toBeInTheDocument()
    expect(screen.getByText('Waits for 1 task')).toBeInTheDocument()
  })

  it('adds a task of the same project and shows why one is refused', async () => {
    vi.mocked(listTasks).mockResolvedValue({
      content: [TASK, testTask(8, { title: 'Design' }), testTask(9, { title: 'Release' }), testTask(10, { title: 'Write texts' })],
      page: 0,
      size: 50,
      totalElements: 4,
      totalPages: 1,
    })
    vi.mocked(addTaskDependency)
      .mockRejectedValueOnce(new ApiError(409, 'CONFLICT', '“Release” already waits for this task, directly or through others.'))
      .mockResolvedValueOnce({ waitsFor: [DESIGN], neededBy: [] })
    renderApp('/tasks/7', 'PROJECT_MANAGER')
    await userEvent.click(await within(await region()).findByRole('button', { name: 'Add' }))

    const dialog = await screen.findByRole('dialog', { name: 'Wait for another task' })
    const list = await within(dialog).findByRole('list', { name: 'Tasks' })
    // Neither the task itself nor what it already waits for.
    expect(within(list).getAllByRole('button').map((b) => b.textContent)).toEqual(['ReleaseTo do', 'Write textsTo do'])
    expect(listTasks).toHaveBeenCalledWith({ q: undefined, projectId: 1, page: 0, size: 50, sort: 'title,asc' })

    await userEvent.click(within(list).getByRole('button', { name: /release/i }))
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('already waits for this task')

    await userEvent.type(within(dialog).getByRole('searchbox'), 'texts')
    await waitFor(() => expect(vi.mocked(listTasks).mock.lastCall?.[0]).toMatchObject({ q: 'texts', projectId: 1 }))
    await userEvent.click(within(dialog).getByRole('button', { name: /write texts/i }))
    expect(addTaskDependency).toHaveBeenLastCalledWith(7, 10)
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Wait for another task' })).not.toBeInTheDocument())
  })

  it('removes a dependency and loads the task again', async () => {
    vi.mocked(removeTaskDependency).mockRejectedValueOnce(new ApiError(0, 'NETWORK_ERROR', 'Unable to reach the server.')).mockResolvedValueOnce()
    renderApp('/tasks/7', 'PROJECT_MANAGER')
    const card = await region()
    await userEvent.click(await within(card).findByRole('button', { name: 'Do not wait for Design' }))
    expect(await within(card).findByRole('alert')).toHaveTextContent('Unable to reach the server.')

    vi.mocked(getTaskDependencies).mockResolvedValue({ waitsFor: [], neededBy: [RELEASE] })
    vi.mocked(getTask).mockResolvedValue({ ...TASK, openDependencies: 0 })
    await userEvent.click(within(card).getByRole('button', { name: 'Do not wait for Design' }))
    expect(removeTaskDependency).toHaveBeenLastCalledWith(7, 8)
    expect(await within(card).findByText('Nothing. Work can go ahead.')).toBeInTheDocument()
    expect(screen.queryByText('Waits for 1 task')).not.toBeInTheDocument()
  })

  it('offers no new dependency on a finished task', async () => {
    vi.mocked(getTask).mockResolvedValue(testTask(7, { title: 'Build login page', status: 'DONE' }))
    renderApp('/tasks/7', 'PROJECT_MANAGER')
    await within(await region()).findByRole('list', { name: 'Waits for' })
    expect(within(await region()).queryByRole('button', { name: 'Add' })).not.toBeInTheDocument()
  })
})
