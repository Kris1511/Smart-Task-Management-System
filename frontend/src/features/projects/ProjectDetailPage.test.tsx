import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { searchDirectory } from '../../api/directory'
import {
  addProjectMember,
  archiveProject,
  changeProjectMemberRole,
  getProject,
  listProjectMembers,
  removeProjectMember,
  restoreProject,
  updateProject,
} from '../../api/projects'
import { getProjectProgress, listTasks } from '../../api/tasks'
import type { ProjectMember } from '../../api/types'
import { renderApp } from '../../test/renderApp'
import { testProject, testTask } from '../../test/fixtures'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './ProjectDetailPage'

vi.mock('../../api/projects', () => ({
  listProjects: vi.fn(),
  getProject: vi.fn(),
  updateProject: vi.fn(),
  archiveProject: vi.fn(),
  restoreProject: vi.fn(),
  listProjectMembers: vi.fn(),
  addProjectMember: vi.fn(),
  changeProjectMemberRole: vi.fn(),
  removeProjectMember: vi.fn(),
}))
vi.mock('../../api/directory', () => ({ searchDirectory: vi.fn() }))
vi.mock('../../api/tasks', () => ({ listTasks: vi.fn(), getProjectProgress: vi.fn() }))

function member(userId: number, fullName: string, overrides: Partial<ProjectMember> = {}): ProjectMember {
  return {
    userId,
    fullName,
    email: `${userId}@test.local`,
    jobTitle: null,
    role: 'EMPLOYEE',
    active: true,
    projectRole: 'MEMBER',
    joinedAt: '2026-12-02T09:00:00Z',
    ...overrides,
  }
}

const OWNER = member(2, 'Test Manager', { role: 'PROJECT_MANAGER', projectRole: 'OWNER' })
const NILA = member(5, 'Nila Rao', { jobTitle: 'Designer' })
const PROJECT = testProject(7, { name: 'Website relaunch', description: 'New site', memberCount: 2, version: 5 })

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getProject).mockResolvedValue(PROJECT)
  vi.mocked(listProjectMembers).mockResolvedValue([OWNER, NILA])
  vi.mocked(listTasks).mockResolvedValue({ content: [], page: 0, size: 5, totalElements: 0, totalPages: 0 })
  vi.mocked(getProjectProgress).mockResolvedValue([
    { projectId: 7, total: 0, done: 0, overdue: 0, byStatus: { TODO: 0, IN_PROGRESS: 0, IN_REVIEW: 0, DONE: 0, BLOCKED: 0 } },
  ])
})

async function openProject(role: 'PROJECT_MANAGER' | 'EMPLOYEE' | 'ADMIN' = 'PROJECT_MANAGER') {
  renderApp('/projects/7', role)
  await screen.findByRole('heading', { level: 1, name: 'Website relaunch' })
  return screen.findByRole('table', { name: 'Project members' })
}

describe('ProjectDetailPage', () => {
  it("summarises the project's tasks and links to the full list", async () => {
    vi.mocked(getProjectProgress).mockResolvedValue([
      { projectId: 7, total: 4, done: 1, overdue: 2, byStatus: { TODO: 2, IN_PROGRESS: 1, IN_REVIEW: 0, DONE: 1, BLOCKED: 0 } },
    ])
    vi.mocked(listTasks).mockResolvedValue({
      content: [testTask(40, { title: 'Design hero section', overdue: true, dueAt: '2026-12-01T18:29:59Z' })],
      page: 0,
      size: 5,
      totalElements: 4,
      totalPages: 1,
    })
    vi.mocked(getProject).mockResolvedValue({ ...PROJECT, canManage: false, myRole: 'MEMBER' })
    renderApp('/projects/7', 'EMPLOYEE')
    const card = await screen.findByRole('region', { name: 'Tasks' })

    expect(await within(card).findByText('25% · 1/4 done')).toBeInTheDocument()
    expect(within(card).getByRole('link', { name: 'Design hero section' })).toHaveAttribute('href', '/tasks/40')
    expect(within(card).getByRole('link', { name: /2 overdue tasks/i })).toHaveAttribute('href', '/tasks?projectId=7&due=overdue')
    expect(within(card).getByRole('link', { name: 'View all tasks' })).toHaveAttribute('href', '/tasks?projectId=7')
    expect(listTasks).toHaveBeenCalledWith({ projectId: 7, page: 0, size: 5, sort: 'dueAt,asc' })
    // Members who cannot manage the project get no "New task" (the server would refuse anyway).
    expect(within(card).queryByRole('button', { name: /new task/i })).not.toBeInTheDocument()
  })

  it('shows the overview and members', async () => {
    const table = await openProject()

    expect(screen.getByText('New site')).toBeInTheDocument()
    expect(within(table).getAllByRole('row')).toHaveLength(3)
    expect(within(table).getByRole('row', { name: /nila rao/i })).toHaveTextContent('Designer')
    expect(within(table).getByRole('row', { name: /test manager/i })).toHaveTextContent('Owner')
  })

  it('treats 404 as "not found or no access"', async () => {
    vi.mocked(getProject).mockRejectedValue(new ApiError(404, 'NOT_FOUND', 'Project 7 was not found.'))
    renderApp('/projects/7', 'EMPLOYEE')
    expect(await screen.findByText('Project not found')).toBeInTheDocument()
    expect(screen.getByText(/you are not a member/i)).toBeInTheDocument()
  })

  it('does not call the API for an invalid project id', async () => {
    renderApp('/projects/abc', 'EMPLOYEE')
    expect(await screen.findByText('Project not found')).toBeInTheDocument()
    expect(getProject).not.toHaveBeenCalled()
  })

  it('hides management controls when the server says the user cannot manage', async () => {
    vi.mocked(getProject).mockResolvedValue({ ...PROJECT, myRole: 'MEMBER', canManage: false })
    const table = await openProject('EMPLOYEE')

    expect(screen.queryByRole('button', { name: /edit/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /archive/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /add member/i })).not.toBeInTheDocument()
    expect(within(table).queryByRole('button', { name: /remove/i })).not.toBeInTheDocument()
    expect(within(table).queryByRole('combobox')).not.toBeInTheDocument()
  })

  it('edits the project', async () => {
    vi.mocked(updateProject).mockResolvedValue({ ...PROJECT, name: 'Website v2' })
    await openProject()

    await userEvent.click(screen.getByRole('button', { name: 'Edit' }))
    const dialog = screen.getByRole('dialog', { name: /edit project/i })
    const name = within(dialog).getByLabelText(/project name/i)
    await userEvent.clear(name)
    await userEvent.type(name, 'Website v2')
    await userEvent.selectOptions(within(dialog).getByLabelText(/status/i), 'ON_HOLD')
    await userEvent.click(within(dialog).getByRole('button', { name: /save changes/i }))

    expect(updateProject).toHaveBeenCalledWith(7, { name: 'Website v2', description: 'New site', status: 'ON_HOLD', startDate: null, endDate: null, version: 5 })
    expect(await screen.findByRole('status')).toHaveTextContent('Project details were saved.')
  })

  it('archives only after confirmation, then offers restore', async () => {
    vi.mocked(archiveProject).mockResolvedValue(undefined)
    await openProject()

    await userEvent.click(screen.getByRole('button', { name: 'Archive' }))
    expect(archiveProject).not.toHaveBeenCalled()
    vi.mocked(getProject).mockResolvedValue({ ...PROJECT, archived: true, archivedAt: '2026-12-18T10:00:00Z' })
    const confirm = screen.getByRole('dialog', { name: /archive "website relaunch"/i })
    await userEvent.click(within(confirm).getByRole('button', { name: 'Archive' }))

    expect(archiveProject).toHaveBeenCalledWith(7)
    expect(await screen.findByText(/this project was archived/i)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /add member/i })).not.toBeInTheDocument()

    vi.mocked(restoreProject).mockResolvedValue(PROJECT)
    await userEvent.click(screen.getByRole('button', { name: /restore/i }))
    expect(restoreProject).toHaveBeenCalledWith(7)
  })

  it('adds a member chosen from the directory, excluding existing members', async () => {
    vi.mocked(searchDirectory).mockResolvedValue([
      { id: 5, fullName: 'Nila Rao', email: '5@test.local', jobTitle: null, role: 'EMPLOYEE', active: true },
      { id: 8, fullName: 'Arjun Mehta', email: 'arjun@test.local', jobTitle: 'Backend', role: 'EMPLOYEE', active: true },
      { id: 9, fullName: 'Priya Lead', email: 'priya@test.local', jobTitle: null, role: 'PROJECT_MANAGER', active: true },
    ])
    vi.mocked(addProjectMember).mockResolvedValue(member(9, 'Priya Lead', { role: 'PROJECT_MANAGER', projectRole: 'MANAGER' }))
    await openProject()

    await userEvent.click(screen.getByRole('button', { name: /add member/i }))
    const dialog = screen.getByRole('dialog', { name: /add member/i })
    const people = await within(dialog).findByRole('list', { name: 'People' })
    expect(within(people).queryByText('Nila Rao')).not.toBeInTheDocument()

    // Employees can only be members.
    await userEvent.click(within(people).getByRole('button', { name: /arjun mehta/i }))
    expect(within(dialog).getByRole('option', { name: 'Manager' })).toBeDisabled()

    await userEvent.click(within(people).getByRole('button', { name: /priya lead/i }))
    await userEvent.selectOptions(within(dialog).getByLabelText(/project role/i), 'MANAGER')
    await userEvent.click(within(dialog).getByRole('button', { name: /add priya lead/i }))

    expect(addProjectMember).toHaveBeenCalledWith(7, 9, 'MANAGER')
    expect(await screen.findByRole('status')).toHaveTextContent('Priya Lead was added as a project manager.')
  })

  it('changes a member role inline and removes a member after confirmation', async () => {
    vi.mocked(changeProjectMemberRole).mockResolvedValue({ ...NILA, projectRole: 'MEMBER' })
    vi.mocked(removeProjectMember).mockResolvedValue(undefined)
    const table = await openProject()

    expect(within(table).queryByRole('combobox', { name: /test manager/i })).not.toBeInTheDocument()
    expect(within(table).queryByRole('button', { name: /remove test manager/i })).not.toBeInTheDocument()

    await userEvent.click(within(table).getByRole('button', { name: 'Remove Nila Rao' }))
    const confirm = screen.getByRole('dialog', { name: /remove nila rao/i })
    await userEvent.click(within(confirm).getByRole('button', { name: 'Remove' }))

    await waitFor(() => expect(removeProjectMember).toHaveBeenCalledWith(7, 5))
    expect(await screen.findByRole('status')).toHaveTextContent('Nila Rao was removed from the project.')
  })

  it('shows server rejections of member changes', async () => {
    vi.mocked(changeProjectMemberRole).mockRejectedValue(
      new ApiError(400, 'BAD_REQUEST', 'Only project managers and administrators can be made project managers.'),
    )
    vi.mocked(listProjectMembers).mockResolvedValue([OWNER, member(6, 'Kabir PM', { role: 'PROJECT_MANAGER' })])
    const table = await openProject()

    await userEvent.selectOptions(within(table).getByRole('combobox', { name: 'Project role for Kabir PM' }), 'MANAGER')

    expect(await screen.findByRole('alert')).toHaveTextContent('Only project managers and administrators')
  })
})
