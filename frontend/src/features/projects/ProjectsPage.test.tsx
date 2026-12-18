import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { createProject, listProjects } from '../../api/projects'
import { getProjectProgress } from '../../api/tasks'
import type { Page, Project } from '../../api/types'
import { testProject } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './ProjectsPage'

vi.mock('../../api/tasks', () => ({ getProjectProgress: vi.fn() }))
vi.mock('../../api/projects', () => ({
  listProjects: vi.fn(),
  createProject: vi.fn(),
  getProject: vi.fn(),
  listProjectMembers: vi.fn(),
}))

function page(content: Project[], overrides: Partial<Page<Project>> = {}): Page<Project> {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: content.length ? 1 : 0, ...overrides }
}

const WEBSITE = testProject(1, {
  name: 'Website relaunch',
  description: 'New marketing site',
  startDate: '2027-01-04',
  endDate: '2027-03-31',
  memberCount: 4,
})
const MOBILE = testProject(2, { name: 'Mobile app', status: 'ON_HOLD', myRole: 'MEMBER', canManage: false })

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listProjects).mockResolvedValue(page([WEBSITE, MOBILE]))
  vi.mocked(createProject).mockReset()
  vi.mocked(getProjectProgress).mockResolvedValue([
    { projectId: 1, total: 8, done: 6, overdue: 1, byStatus: { TODO: 1, IN_PROGRESS: 1, IN_REVIEW: 0, DONE: 6, BLOCKED: 0 } },
    { projectId: 2, total: 0, done: 0, overdue: 0, byStatus: { TODO: 0, IN_PROGRESS: 0, IN_REVIEW: 0, DONE: 0, BLOCKED: 0 } },
  ])
})

describe('ProjectsPage', () => {
  it('lists projects with owner, members, status, dates and links to details', async () => {
    renderApp('/projects', 'PROJECT_MANAGER')
    const table = await screen.findByRole('table', { name: 'Projects' })

    const row = within(table).getByRole('row', { name: /website relaunch/i })
    expect(within(row).getByRole('link', { name: 'Website relaunch' })).toHaveAttribute('href', '/projects/1')
    expect(within(row).getByText('New marketing site')).toBeInTheDocument()
    expect(within(row).getByText('4')).toBeInTheDocument()
    expect(within(row).getByText('Active')).toBeInTheDocument()
    expect(within(row).getByText(/2027/)).toBeInTheDocument()
    expect(within(table).getByRole('row', { name: /mobile app/i })).toHaveTextContent('On hold')
    expect(listProjects).toHaveBeenCalledWith({ page: 0, size: 20, sort: 'updatedAt,desc' })
  })

  it('shows task progress for the projects on the page', async () => {
    renderApp('/projects', 'EMPLOYEE')
    const table = await screen.findByRole('table', { name: 'Projects' })
    const website = within(table).getByRole('row', { name: /website relaunch/i })
    expect(await within(website).findByRole('progressbar', { name: 'Tasks done' })).toHaveAttribute('aria-valuenow', '75')
    expect(within(website).getByText('75% · 6/8 done')).toBeInTheDocument()
    expect(within(within(table).getByRole('row', { name: /mobile app/i })).getByText('No tasks')).toBeInTheDocument()
    expect(getProjectProgress).toHaveBeenCalledWith([1, 2])
  })

  it('offers "New project" to managers and admins but not employees', async () => {
    renderApp('/projects', 'EMPLOYEE')
    await screen.findByRole('table', { name: 'Projects' })
    expect(screen.queryByRole('button', { name: /new project/i })).not.toBeInTheDocument()
  })

  it('sends filters to the server and shows archived projects on request', async () => {
    renderApp('/projects', 'ADMIN')
    await screen.findByRole('table', { name: 'Projects' })

    await userEvent.type(screen.getByRole('searchbox', { name: /search projects/i }), 'web')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /status/i }), 'ACTIVE')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /show/i }), 'archived')

    await waitFor(() =>
      expect(listProjects).toHaveBeenLastCalledWith({ q: 'web', status: 'ACTIVE', archived: true, page: 0, size: 20, sort: 'updatedAt,desc' }),
    )
  })

  it('explains an empty list differently for employees', async () => {
    vi.mocked(listProjects).mockResolvedValue(page([]))
    renderApp('/projects', 'EMPLOYEE')
    expect(await screen.findByText(/once a project manager adds you/i)).toBeInTheDocument()
  })

  it('shows an error with retry', async () => {
    vi.mocked(listProjects).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Server error.'))
    renderApp('/projects', 'EMPLOYEE')
    expect(await screen.findByText(/could not load projects/i)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('table', { name: 'Projects' })).toBeInTheDocument()
  })

  it('validates the new-project form, creates the project and opens it', async () => {
    vi.mocked(createProject).mockResolvedValue(testProject(9, { name: 'Data platform' }))
    const { router } = renderApp('/projects', 'PROJECT_MANAGER')
    await screen.findByRole('table', { name: 'Projects' })

    await userEvent.click(screen.getByRole('button', { name: /new project/i }))
    const dialog = screen.getByRole('dialog', { name: /new project/i })
    await userEvent.type(within(dialog).getByLabelText(/start date/i), '2027-05-01')
    await userEvent.type(within(dialog).getByLabelText(/end date/i), '2027-04-01')
    await userEvent.click(within(dialog).getByRole('button', { name: /create project/i }))
    expect(within(dialog).getByText('Project name is required.')).toBeInTheDocument()
    expect(within(dialog).getByText('The end date cannot be before the start date.')).toBeInTheDocument()
    expect(createProject).not.toHaveBeenCalled()

    await userEvent.type(within(dialog).getByLabelText(/project name/i), ' Data platform ')
    await userEvent.clear(within(dialog).getByLabelText(/end date/i))
    await userEvent.click(within(dialog).getByRole('button', { name: /create project/i }))

    expect(createProject).toHaveBeenCalledWith({
      name: 'Data platform',
      description: null,
      status: 'ACTIVE',
      startDate: '2027-05-01',
      endDate: null,
    })
    await waitFor(() => expect(router.state.location.pathname).toBe('/projects/9'))
  })
})
