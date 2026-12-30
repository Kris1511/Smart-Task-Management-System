import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjectMembers, listProjects } from '../../api/projects'
import { changeTaskStatus, createTask, getTask, listTaskComments, listTaskHistory, listTasks } from '../../api/tasks'
import type { Page, Project, ProjectMember, Task } from '../../api/types'
import { testProject, testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({
  listTasks: vi.fn(),
  getTask: vi.fn(),
  createTask: vi.fn(),
  changeTaskStatus: vi.fn(),
  listTaskComments: vi.fn(),
  listTaskHistory: vi.fn(),
}))

function page<T>(content: T[], overrides: Partial<Page<T>> = {}): Page<T> {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: content.length ? 1 : 0, ...overrides }
}

const LOGIN = testTask(11, {
  title: 'Build login page',
  status: 'IN_PROGRESS',
  priority: 'HIGH',
  assignee: { id: 3, fullName: 'Nila Employee' },
  dueAt: '2026-12-10T18:29:59Z',
  overdue: true,
})
const DOCS = testTask(12, { title: 'Write docs', project: { id: 2, name: 'Mobile app' }, canChangeStatus: false, canEdit: false })
const WEBSITE = testProject(1, { name: 'Website relaunch' })
const READ_ONLY = testProject(2, { name: 'Mobile app', canManage: false, myRole: 'MEMBER' })
const DEFAULT_QUERY = { page: 0, size: 20, sort: 'dueAt,asc' }

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listTasks).mockResolvedValue(page([LOGIN, DOCS]))
  vi.mocked(listProjects).mockResolvedValue(page<Project>([WEBSITE, READ_ONLY], { size: 100 }))
  vi.mocked(listTaskComments).mockResolvedValue([])
  vi.mocked(listTaskHistory).mockResolvedValue([])
})

describe('TasksPage', () => {
  it('lists tasks with project, assignee, status, priority and due date', async () => {
    renderApp('/tasks', 'PROJECT_MANAGER')
    const table = await screen.findByRole('table', { name: 'Tasks' })

    const row = within(table).getByRole('row', { name: /build login page/i })
    expect(within(row).getByRole('link', { name: 'Build login page' })).toHaveAttribute('href', '/tasks/11')
    expect(within(row).getByText('Website relaunch')).toBeInTheDocument()
    expect(within(row).getByText('Nila Employee')).toBeInTheDocument()
    expect(within(row).getByRole('combobox', { name: /status of build login page/i })).toHaveValue('IN_PROGRESS')
    expect(within(row).getByText('High')).toBeInTheDocument()
    expect(within(row).getByText(/overdue/i)).toBeInTheDocument()
    // Without permission the status is shown, not editable.
    const docs = within(table).getByRole('row', { name: /write docs/i })
    expect(within(docs).queryByRole('combobox')).not.toBeInTheDocument()
    expect(within(docs).getByText('To do')).toBeInTheDocument()
    expect(within(docs).getByText('Unassigned')).toBeInTheDocument()
    expect(listTasks).toHaveBeenCalledWith(DEFAULT_QUERY)
  })

  it('shows only my tasks on /tasks/my', async () => {
    renderApp('/tasks/my', 'EMPLOYEE')
    expect(await screen.findByRole('heading', { level: 1, name: 'My tasks' })).toBeInTheDocument()
    await screen.findByRole('table', { name: 'My tasks' })
    expect(listTasks).toHaveBeenCalledWith({ ...DEFAULT_QUERY, assignee: 'me' })
    expect(screen.queryByRole('combobox', { name: /assignee/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /new task/i })).not.toBeInTheDocument()
  })

  it('sends filters to the server and keeps them in the URL', async () => {
    const { router } = renderApp('/tasks', 'PROJECT_MANAGER')
    await screen.findByRole('table', { name: 'Tasks' })

    await userEvent.selectOptions(screen.getByRole('combobox', { name: /^status$/i }), 'BLOCKED')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /priority/i }), 'URGENT')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /assignee/i }), 'unassigned')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /due/i }), 'overdue')
    // The header has its own task search; use the one in the list card.
    await userEvent.type(within(screen.getByRole('region', { name: 'Tasks' })).getByRole('searchbox', { name: /search tasks/i }), 'api')

    await waitFor(() =>
      expect(listTasks).toHaveBeenLastCalledWith({
        ...DEFAULT_QUERY,
        q: 'api',
        status: 'BLOCKED',
        priority: 'URGENT',
        assignee: 'unassigned',
        overdue: true,
      }),
    )
    expect(Object.fromEntries(new URLSearchParams(router.state.location.search))).toEqual({
      status: 'BLOCKED',
      priority: 'URGENT',
      assignee: 'unassigned',
      due: 'overdue',
      q: 'api',
    })
  })

  it('applies a search and project from the URL (header search, project links)', async () => {
    renderApp('/tasks?q=login&projectId=1', 'EMPLOYEE')
    await screen.findByRole('table', { name: 'Tasks' })
    expect(listTasks).toHaveBeenCalledWith({ ...DEFAULT_QUERY, q: 'login', projectId: 1 })
    expect(within(screen.getByRole('region', { name: 'Tasks' })).getByRole('searchbox', { name: /search tasks/i })).toHaveValue('login')
    await waitFor(() => expect(screen.getByRole('combobox', { name: /project/i })).toHaveValue('1'))
  })

  it('turns "due today" into the local day as UTC instants', async () => {
    renderApp('/tasks?due=today', 'EMPLOYEE')
    await screen.findByRole('table', { name: 'Tasks' })
    const now = new Date()
    const start = new Date(now.getFullYear(), now.getMonth(), now.getDate())
    const end = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)
    expect(listTasks).toHaveBeenCalledWith({ ...DEFAULT_QUERY, dueFrom: start.toISOString(), dueTo: end.toISOString() })
  })

  it('changes a status inline and shows a server rejection', async () => {
    vi.mocked(changeTaskStatus).mockResolvedValueOnce({ ...LOGIN, status: 'DONE' })
    renderApp('/tasks', 'EMPLOYEE')
    const select = await screen.findByRole('combobox', { name: /status of build login page/i })

    await userEvent.selectOptions(select, 'DONE')
    expect(changeTaskStatus).toHaveBeenCalledWith(11, 'DONE')

    vi.mocked(changeTaskStatus).mockRejectedValueOnce(
      new ApiError(403, 'FORBIDDEN', "Only the task's assignee or the project's managers can change its status."),
    )
    await userEvent.selectOptions(select, 'BLOCKED')
    expect(await screen.findByRole('alert')).toHaveTextContent(/only the task's assignee/i)
  })

  it('shows a board with one column per status', async () => {
    renderApp('/tasks?view=board&status=DONE', 'PROJECT_MANAGER')
    const todo = await screen.findByRole('region', { name: 'To do (1)' })
    expect(within(todo).getByRole('link', { name: 'Write docs' })).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'In progress (1)' })).getByText('Build login page')).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Done (0)' })).toHaveTextContent('No tasks')
    // The board ignores the status filter and loads one large page.
    expect(listTasks).toHaveBeenCalledWith({ page: 0, size: 100, sort: 'dueAt,asc' })
    expect(screen.queryByRole('combobox', { name: /^status$/i })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Board' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('explains empty lists and recovers from errors', async () => {
    vi.mocked(listTasks).mockResolvedValueOnce(page<Task>([]))
    renderApp('/tasks/my', 'EMPLOYEE')
    expect(await screen.findByText('Nothing assigned to you')).toBeInTheDocument()
  })

  it('shows an error with a retry', async () => {
    vi.mocked(listTasks).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Something went wrong.'))
    renderApp('/tasks', 'EMPLOYEE')
    expect(await screen.findByText('Could not load tasks')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('table', { name: 'Tasks' })).toBeInTheDocument()
  })

  it('lets a manager create a task in a project they manage, assigned to a member', async () => {
    const members: ProjectMember[] = [
      { userId: 2, fullName: 'Test Manager', email: 'pm@test.local', jobTitle: null, role: 'PROJECT_MANAGER', active: true, projectRole: 'OWNER', joinedAt: '2026-12-01T09:00:00Z' },
      { userId: 3, fullName: 'Nila Employee', email: 'n@test.local', jobTitle: null, role: 'EMPLOYEE', active: true, projectRole: 'MEMBER', joinedAt: '2026-12-01T09:00:00Z' },
      { userId: 4, fullName: 'Gone Employee', email: 'g@test.local', jobTitle: null, role: 'EMPLOYEE', active: false, projectRole: 'MEMBER', joinedAt: '2026-12-01T09:00:00Z' },
    ]
    vi.mocked(listProjectMembers).mockResolvedValue(members)
    const created = testTask(30, { title: 'Set up CI' })
    vi.mocked(createTask).mockResolvedValue(created)
    vi.mocked(getTask).mockResolvedValue(created)
    const { router } = renderApp('/tasks', 'PROJECT_MANAGER')
    await screen.findByRole('table', { name: 'Tasks' })

    await userEvent.click(screen.getByRole('button', { name: /new task/i }))
    const dialog = await screen.findByRole('dialog', { name: 'New task' })
    // Only projects the user manages are offered.
    const projectSelect = within(dialog).getByRole('combobox', { name: /project/i })
    expect(within(projectSelect).queryByRole('option', { name: 'Mobile app' })).not.toBeInTheDocument()

    await userEvent.click(within(dialog).getByRole('button', { name: /create task/i }))
    expect(within(dialog).getByText('Choose a project.')).toBeInTheDocument()
    expect(within(dialog).getByText('Title is required.')).toBeInTheDocument()
    expect(createTask).not.toHaveBeenCalled()

    await userEvent.selectOptions(projectSelect, '1')
    const assignee = within(dialog).getByRole('combobox', { name: /assignee/i })
    await waitFor(() => expect(within(assignee).getByRole('option', { name: 'Nila Employee' })).toBeInTheDocument())
    expect(within(assignee).queryByRole('option', { name: 'Gone Employee' })).not.toBeInTheDocument()
    await userEvent.selectOptions(assignee, '3')
    await userEvent.type(within(dialog).getByRole('textbox', { name: /title/i }), '  Set up CI ')
    await userEvent.selectOptions(within(dialog).getByRole('combobox', { name: /priority/i }), 'URGENT')
    await userEvent.type(within(dialog).getByLabelText(/due date/i), '2027-01-15')
    await userEvent.type(within(dialog).getByRole('spinbutton', { name: /estimate/i }), '1.5')
    await userEvent.click(within(dialog).getByRole('button', { name: /create task/i }))

    await waitFor(() =>
      expect(createTask).toHaveBeenCalledWith({
        projectId: 1,
        title: 'Set up CI',
        description: null,
        assigneeUserId: 3,
        status: 'TODO',
        priority: 'URGENT',
        dueAt: new Date(2027, 0, 15, 23, 59, 59).toISOString(),
        estimatedMinutes: 90,
      }),
    )
    await waitFor(() => expect(router.state.location.pathname).toBe('/tasks/30'))
    expect(await screen.findByText('Task "Set up CI" was created.')).toBeInTheDocument()
  })

  it('tells a manager without manageable projects why they cannot create a task', async () => {
    vi.mocked(listProjects).mockResolvedValue(page<Project>([READ_ONLY], { size: 100 }))
    renderApp('/tasks', 'PROJECT_MANAGER')
    await screen.findByRole('table', { name: 'Tasks' })
    await userEvent.click(screen.getByRole('button', { name: /new task/i }))
    expect(await screen.findByText(/only to active projects you own or manage/i)).toBeInTheDocument()
  })
})
