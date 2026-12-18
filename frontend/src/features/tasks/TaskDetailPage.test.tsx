import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjectMembers, listProjects } from '../../api/projects'
import {
  addTaskComment,
  changeTaskStatus,
  deleteTask,
  getTask,
  listTaskComments,
  listTaskHistory,
  listTasks,
  updateTask,
} from '../../api/tasks'
import type { TaskEvent } from '../../api/types'
import { testProject, testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({
  listTasks: vi.fn(),
  getTask: vi.fn(),
  updateTask: vi.fn(),
  changeTaskStatus: vi.fn(),
  deleteTask: vi.fn(),
  listTaskComments: vi.fn(),
  addTaskComment: vi.fn(),
  listTaskHistory: vi.fn(),
}))

const TASK = testTask(7, {
  title: 'Build login page',
  description: 'Form, validation and API call',
  status: 'IN_PROGRESS',
  priority: 'HIGH',
  assignee: { id: 3, fullName: 'Nila Employee' },
  dueAt: '2027-01-15T18:29:59Z',
})
const HISTORY: TaskEvent[] = [
  { id: 1, type: 'CREATED', actor: { id: 2, fullName: 'Test Manager' }, oldValue: null, newValue: null, createdAt: '2026-12-01T09:00:00Z' },
  { id: 2, type: 'STATUS_CHANGED', actor: { id: 3, fullName: 'Nila Employee' }, oldValue: 'TODO', newValue: 'IN_PROGRESS', createdAt: '2026-12-02T09:00:00Z' },
]

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getTask).mockResolvedValue(TASK)
  vi.mocked(listTaskComments).mockResolvedValue([
    { id: 1, author: { id: 3, fullName: 'Nila Employee' }, body: 'Started on the form', createdAt: '2026-12-02T10:00:00Z' },
  ])
  vi.mocked(listTaskHistory).mockResolvedValue(HISTORY)
  vi.mocked(listTasks).mockResolvedValue({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })
})

describe('TaskDetailPage', () => {
  it('shows the task with details, comments and history', async () => {
    renderApp('/tasks/7', 'PROJECT_MANAGER')
    expect(await screen.findByRole('heading', { level: 1, name: 'Build login page' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Website relaunch' })).toHaveAttribute('href', '/projects/1')
    expect(screen.getByText('Form, validation and API call')).toBeInTheDocument()

    const details = screen.getByRole('region', { name: 'Details' })
    expect(within(details).getByRole('combobox', { name: /status of build login page/i })).toHaveValue('IN_PROGRESS')
    expect(within(details).getByText('Nila Employee')).toBeInTheDocument()
    expect(within(details).getByText('Test Manager')).toBeInTheDocument()
    expect(within(details).getByText(/2027/)).toBeInTheDocument()

    expect(await screen.findByText('Started on the form')).toBeInTheDocument()
    const history = screen.getByRole('region', { name: 'History' })
    expect(await within(history).findByText(/changed the status from To do to In progress/)).toBeInTheDocument()
    expect(within(history).getByText(/created the task/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Edit' })).toBeInTheDocument()
  })

  it('says "not found" for missing tasks and tasks in other projects alike', async () => {
    vi.mocked(getTask).mockRejectedValue(new ApiError(404, 'NOT_FOUND', 'Task 7 was not found.'))
    renderApp('/tasks/7', 'EMPLOYEE')
    expect(await screen.findByText('Task not found')).toBeInTheDocument()
  })

  it('lets the assignee change the status but not edit or delete', async () => {
    vi.mocked(getTask).mockResolvedValue({ ...TASK, canEdit: false })
    vi.mocked(changeTaskStatus).mockResolvedValue({ ...TASK, status: 'IN_REVIEW', canEdit: false })
    renderApp('/tasks/7', 'EMPLOYEE')
    const select = await screen.findByRole('combobox', { name: /status of build login page/i })
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument()

    await userEvent.selectOptions(select, 'IN_REVIEW')
    expect(changeTaskStatus).toHaveBeenCalledWith(7, 'IN_REVIEW')
    expect(await screen.findByText('Status changed to In review.')).toBeInTheDocument()
  })

  it('is read-only when the project is archived', async () => {
    vi.mocked(getTask).mockResolvedValue({ ...TASK, projectArchived: true, canEdit: false, canChangeStatus: false, canComment: false })
    renderApp('/tasks/7', 'PROJECT_MANAGER')
    expect(await screen.findByText(/project is archived/i)).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: /status of/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('textbox', { name: /add a comment/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
  })

  it('posts a comment and checks for an empty one first', async () => {
    vi.mocked(addTaskComment).mockResolvedValue({ id: 2, author: { id: 3, fullName: 'Test Employee' }, body: 'Done soon', createdAt: '2026-12-03T10:00:00Z' })
    renderApp('/tasks/7', 'EMPLOYEE')
    const box = await screen.findByRole('textbox', { name: /add a comment/i })

    await userEvent.click(screen.getByRole('button', { name: /post comment/i }))
    expect(screen.getByText('Write a comment first.')).toBeInTheDocument()
    expect(addTaskComment).not.toHaveBeenCalled()

    await userEvent.type(box, '  Done soon ')
    await userEvent.click(screen.getByRole('button', { name: /post comment/i }))
    expect(addTaskComment).toHaveBeenCalledWith(7, 'Done soon')
    await waitFor(() => expect(box).toHaveValue(''))
  })

  it('edits the task, keeping the due day', async () => {
    vi.mocked(listProjects).mockResolvedValue({ content: [testProject(1)], page: 0, size: 100, totalElements: 1, totalPages: 1 })
    vi.mocked(listProjectMembers).mockResolvedValue([
      { userId: 3, fullName: 'Nila Employee', email: 'n@test.local', jobTitle: null, role: 'EMPLOYEE', active: true, projectRole: 'MEMBER', joinedAt: '2026-12-01T09:00:00Z' },
    ])
    vi.mocked(updateTask).mockResolvedValue({ ...TASK, title: 'Build sign-in page' })
    renderApp('/tasks/7', 'PROJECT_MANAGER')
    await userEvent.click(await screen.findByRole('button', { name: 'Edit' }))
    const dialog = await screen.findByRole('dialog', { name: 'Edit task' })
    const title = within(dialog).getByRole('textbox', { name: /title/i })
    const dueDay = new Date(TASK.dueAt!)
    const pad = (n: number) => String(n).padStart(2, '0')
    expect(within(dialog).getByLabelText(/due date/i)).toHaveValue(`${dueDay.getFullYear()}-${pad(dueDay.getMonth() + 1)}-${pad(dueDay.getDate())}`)
    await waitFor(() => expect(within(dialog).getByRole('combobox', { name: /assignee/i })).toHaveValue('3'))

    await userEvent.clear(title)
    await userEvent.type(title, 'Build sign-in page')
    await userEvent.click(within(dialog).getByRole('button', { name: /save changes/i }))

    await waitFor(() =>
      expect(updateTask).toHaveBeenCalledWith(7, {
        title: 'Build sign-in page',
        description: 'Form, validation and API call',
        assigneeUserId: 3,
        status: 'IN_PROGRESS',
        priority: 'HIGH',
        dueAt: new Date(dueDay.getFullYear(), dueDay.getMonth(), dueDay.getDate(), 23, 59, 59).toISOString(),
      }),
    )
    expect(await screen.findByText('Task details were saved.')).toBeInTheDocument()
  })

  it('deletes the task after confirmation and returns to the list', async () => {
    vi.mocked(deleteTask).mockResolvedValue(undefined)
    const { router } = renderApp('/tasks/7', 'PROJECT_MANAGER')
    await userEvent.click(await screen.findByRole('button', { name: 'Delete' }))
    const confirm = await screen.findByRole('dialog', { name: /delete "build login page"/i })
    await userEvent.click(within(confirm).getByRole('button', { name: 'Delete' }))

    expect(deleteTask).toHaveBeenCalledWith(7)
    await waitFor(() => expect(router.state.location.pathname).toBe('/tasks'))
    expect(await screen.findByText('Task "Build login page" was deleted.')).toBeInTheDocument()
  })
})
