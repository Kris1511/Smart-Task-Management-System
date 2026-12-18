import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { addProjectMember, listProjects } from '../../api/projects'
import { listTeam } from '../../api/team'
import type { Page, TeamMember } from '../../api/types'
import { testMember, testProject } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import './TeamPage'

vi.mock('../../api/team', () => ({ listTeam: vi.fn() }))
vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn(), addProjectMember: vi.fn() }))

function page(content: TeamMember[], total = content.length): Page<TeamMember> {
  return { content, page: 0, size: 20, totalElements: total, totalPages: Math.max(1, Math.ceil(total / 20)) }
}

const asha = testMember(4, {
  fullName: 'Asha Rao',
  jobTitle: 'Developer',
  projects: [
    { id: 1, name: 'Website relaunch', projectRole: 'MEMBER' },
    { id: 3, name: 'Billing', projectRole: 'MEMBER' },
    { id: 5, name: 'Mobile app', projectRole: 'MEMBER' },
    { id: 6, name: 'Data warehouse', projectRole: 'MEMBER' },
  ],
  openTasks: 7,
  overdueTasks: 2,
  workload: 'HIGH',
})
const ravi = testMember(5, { fullName: 'Ravi Kumar', active: false, projects: [{ id: 1, name: 'Website relaunch', projectRole: 'MEMBER' }] })

beforeEach(() => {
  vi.mocked(listTeam).mockReset()
  vi.mocked(addProjectMember).mockReset()
  vi.mocked(listProjects).mockResolvedValue({
    content: [
      testProject(1, { name: 'Website relaunch' }),
      testProject(2, { name: 'Onboarding' }),
      testProject(7, { name: 'Read only', canManage: false }),
      testProject(8, { name: 'Old', archived: true }),
    ],
    page: 0,
    size: 100,
    totalElements: 4,
    totalPages: 1,
  })
})

describe('TeamPage', () => {
  it('lists members with role, projects, open and overdue tasks and workload', async () => {
    vi.mocked(listTeam).mockResolvedValue(page([asha, ravi]))
    renderApp('/team', 'EMPLOYEE')

    const table = await screen.findByRole('table', { name: 'Team members' })
    const row = within(table).getByText('Asha Rao').closest('tr')!
    expect(row).toHaveTextContent('Developer · person4@test.local')
    expect(row).toHaveTextContent('Employee')
    expect(within(row).getByRole('link', { name: 'Website relaunch' })).toHaveAttribute('href', '/projects/1')
    expect(within(row).getByText(/\+1 more/)).toHaveTextContent('+1 more: Data warehouse')
    expect(row).toHaveTextContent(/7\s*2\s*High load/)
    expect(within(row).getByRole('link', { name: 'View tasks for Asha Rao' })).toHaveAttribute('href', '/tasks?assignee=4')

    expect(within(table).getByText('Ravi Kumar').closest('tr')).toHaveTextContent('Inactive')
    expect(listTeam).toHaveBeenCalledWith({ q: undefined, projectId: undefined, page: 0, size: 20, sort: 'name,asc' })
    // Employees cannot add people to projects.
    expect(screen.queryByRole('button', { name: /add .* to a project/i })).not.toBeInTheDocument()
  })

  it('searches, filters by project and sorts on the server', async () => {
    vi.mocked(listTeam).mockResolvedValue(page([asha]))
    renderApp('/team?project=1&sort=workload,desc', 'EMPLOYEE')
    await screen.findByRole('table', { name: 'Team members' })
    expect(listTeam).toHaveBeenLastCalledWith(expect.objectContaining({ projectId: 1, sort: 'workload,desc' }))

    await userEvent.type(screen.getByRole('searchbox', { name: 'Search team members' }), 'asha')
    await waitFor(() => expect(listTeam).toHaveBeenLastCalledWith(expect.objectContaining({ q: 'asha', page: 0 })))

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Sort by' }), 'Most open tasks')
    await waitFor(() => expect(listTeam).toHaveBeenLastCalledWith(expect.objectContaining({ sort: 'openTasks,desc' })))
  })

  it('lets a manager add an active member to another project they manage', async () => {
    vi.mocked(listTeam).mockResolvedValue(page([asha, ravi]))
    vi.mocked(addProjectMember).mockResolvedValue({
      userId: 4,
      fullName: 'Asha Rao',
      email: 'person4@test.local',
      jobTitle: 'Developer',
      role: 'EMPLOYEE',
      active: true,
      projectRole: 'MEMBER',
      joinedAt: '2026-12-18T10:00:00Z',
    })
    renderApp('/team', 'PROJECT_MANAGER')

    await userEvent.click(await screen.findByRole('button', { name: 'Add Asha Rao to a project' }))
    // Inactive people cannot be added.
    expect(screen.queryByRole('button', { name: 'Add Ravi Kumar to a project' })).not.toBeInTheDocument()

    const dialog = screen.getByRole('dialog', { name: 'Add Asha Rao to a project' })
    const options = within(within(dialog).getByRole('combobox', { name: 'Project' })).getAllByRole('option')
    // Only managed, live projects she is not in yet.
    expect(options.map((o) => o.textContent)).toEqual(['Choose a project', 'Onboarding'])
    expect(within(dialog).getByRole('option', { name: 'Manager' })).toBeDisabled()

    await userEvent.click(within(dialog).getByRole('button', { name: 'Add to project' }))
    expect(within(dialog).getByText('Choose a project.')).toBeInTheDocument()
    expect(addProjectMember).not.toHaveBeenCalled()

    await userEvent.selectOptions(within(dialog).getByRole('combobox', { name: 'Project' }), 'Onboarding')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add to project' }))

    expect(await screen.findByText('Asha Rao was added to Onboarding.')).toBeInTheDocument()
    expect(addProjectMember).toHaveBeenCalledWith(2, 4, 'MEMBER')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('shows the server refusal in the dialog', async () => {
    vi.mocked(listTeam).mockResolvedValue(page([asha]))
    vi.mocked(addProjectMember).mockRejectedValue(new ApiError(403, 'FORBIDDEN', 'You cannot manage this project.'))
    renderApp('/team', 'PROJECT_MANAGER')

    await userEvent.click(await screen.findByRole('button', { name: 'Add Asha Rao to a project' }))
    const dialog = screen.getByRole('dialog')
    await userEvent.selectOptions(within(dialog).getByRole('combobox', { name: 'Project' }), 'Onboarding')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add to project' }))
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('You cannot manage this project.')
  })

  it('has empty and error states', async () => {
    vi.mocked(listTeam).mockResolvedValueOnce(page([]))
    const first = renderApp('/team', 'EMPLOYEE')
    expect(await screen.findByText('No team members yet')).toBeInTheDocument()
    first.unmount()

    vi.mocked(listTeam).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'The server encountered an error.'))
    renderApp('/team', 'EMPLOYEE')
    expect(await screen.findByText("We couldn't load team members")).toBeInTheDocument()
    expect(screen.getByText('The server encountered an error.')).toBeInTheDocument()
  })
})
