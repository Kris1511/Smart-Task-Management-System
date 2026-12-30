import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjects } from '../../api/projects'
import { listTasks, reassignTasks } from '../../api/tasks'
import { listTeam } from '../../api/team'
import type { TeamMember } from '../../api/types'
import { testMember, testProject, testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './WorkloadPage'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn() }))
vi.mock('../../api/tasks', () => ({ listTasks: vi.fn(), reassignTasks: vi.fn() }))

const page = <T,>(content: T[]) => ({ content, page: 0, size: 20, totalElements: content.length, totalPages: 1 })
const both = [
  { id: 1, name: 'Website', projectRole: 'MEMBER' as const },
  { id: 2, name: 'Shop', projectRole: 'MEMBER' as const },
]
const busy = testMember(4, { fullName: 'Asha Rao', projects: both, openTasks: 11, overdueTasks: 2, completedTasks: 6, estimatedMinutes: 1500, tasksWithoutEstimate: 3, workload: 'OVERLOADED' })
const free = testMember(5, { fullName: 'Ravi Kumar', projects: both, openTasks: 1, workload: 'LIGHT' })
const websiteOnly = testMember(6, { fullName: 'Tom Berg', projects: [both[0]], openTasks: 2, workload: 'BALANCED' })
const gone = testMember(7, { fullName: 'Ines Old', projects: both, openTasks: 0, active: false })

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listTeam).mockResolvedValue(page<TeamMember>([busy, free, websiteOnly, gone]))
  vi.mocked(listProjects).mockResolvedValue(page([testProject(1, { name: 'Website' }), testProject(2, { name: 'Shop' })]))
  vi.mocked(listTasks).mockResolvedValue(
    page([
      testTask(10, { title: 'Header', project: { id: 1, name: 'Website' } }),
      testTask(11, { title: 'Checkout', project: { id: 2, name: 'Shop' } }),
      testTask(12, { title: 'Not mine to move', project: { id: 3, name: 'Other' }, canEdit: false }),
    ]),
  )
})

const openDialog = async () => {
  renderApp('/team/workload', 'PROJECT_MANAGER')
  await userEvent.click(await screen.findByRole('button', { name: 'Move tasks of Asha Rao' }))
  const dialog = within(await screen.findByRole('dialog', { name: 'Move tasks of Asha Rao' }))
  await dialog.findByRole('checkbox', { name: /Header/ })
  return dialog
}

describe('WorkloadPage', () => {
  it('shows who has how much to do, as a chart and in numbers', async () => {
    renderApp('/team/workload', 'EMPLOYEE')
    const table = await screen.findByRole('table', { name: 'Workload per person' })
    const row = within(table).getByText('Asha Rao').closest('tr')!
    expect(within(row).getAllByRole('cell').map((c) => c.textContent)).toEqual(
      ['Asha Rao', '11', '2', '6', '25 h3 without estimate', 'Overloaded', ''])
    expect(listTeam).toHaveBeenCalledWith({ projectId: undefined, page: 0, size: 20, sort: 'openTasks,desc' })

    const chart = screen.getByRole('figure', { name: 'Open tasks per person' })
    expect(within(chart).getAllByTitle('Asha Rao: 11 open, 2 of them overdue')[0]).toHaveTextContent('11 open · 2 overdue')
    // Employees look, managers move.
    expect(screen.queryByRole('button', { name: /Move tasks/ })).not.toBeInTheDocument()
  })

  it('filters by project and sorts on the server', async () => {
    renderApp('/team/workload', 'EMPLOYEE')
    await screen.findByRole('option', { name: 'Shop' })
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Project' }), 'Shop')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Sort by' }), 'Most overdue tasks')
    await waitFor(() => expect(listTeam).toHaveBeenLastCalledWith({ projectId: 2, page: 0, size: 20, sort: 'overdueTasks,desc' }))
  })

  it('offers only active people who are members of every chosen project', async () => {
    const dialog = await openDialog()
    expect(listTasks).toHaveBeenCalledWith(expect.objectContaining({ assignee: '4', open: true }))
    expect(dialog.queryByRole('checkbox', { name: /Not mine/ })).not.toBeInTheDocument()
    const target = dialog.getByRole('combobox', { name: /Give them to/ })
    expect(target).toBeDisabled()

    const names = () => within(target).getAllByRole('option').slice(1).map((o) => o.textContent)
    await userEvent.click(dialog.getByRole('checkbox', { name: /Header/ }))
    expect(names()).toEqual(['Ravi Kumar — 1 open (Light)', 'Tom Berg — 2 open (Balanced)'])
    await userEvent.selectOptions(target, '6')
    // Tom is not in the shop project, so the choice is no longer possible.
    await userEvent.click(dialog.getByRole('checkbox', { name: /Checkout/ }))
    expect(names()).toEqual(['Ravi Kumar — 1 open (Light)'])
    expect(target).toHaveValue('')
    await userEvent.click(dialog.getByRole('button', { name: 'Move tasks' }))
    expect(dialog.getByRole('alert')).toHaveTextContent('Choose who gets the tasks.')
    expect(reassignTasks).not.toHaveBeenCalled()
  })

  it('moves the chosen tasks and says so; a refusal keeps the dialog open', async () => {
    vi.mocked(reassignTasks).mockRejectedValueOnce(new ApiError(409, 'CONFLICT', '“Header” is finished.')).mockResolvedValue([])
    const dialog = await openDialog()
    await userEvent.click(dialog.getByRole('checkbox', { name: /Header/ }))
    await userEvent.click(dialog.getByRole('checkbox', { name: /Checkout/ }))
    await userEvent.selectOptions(dialog.getByRole('combobox', { name: /Give them to/ }), '5')
    await userEvent.click(dialog.getByRole('button', { name: 'Move tasks' }))
    expect(await dialog.findByRole('alert')).toHaveTextContent('“Header” is finished.')

    await userEvent.click(dialog.getByRole('button', { name: 'Move tasks' }))
    expect(await screen.findByText('2 tasks were moved from Asha Rao to Ravi Kumar.')).toBeInTheDocument()
    expect(reassignTasks).toHaveBeenLastCalledWith([10, 11], 5)
    expect(screen.queryByRole('dialog', { name: /Move tasks/ })).not.toBeInTheDocument()
  })

  it('has empty and error states', async () => {
    vi.mocked(listTeam).mockResolvedValueOnce(page<TeamMember>([]))
    const first = renderApp('/team/workload', 'EMPLOYEE')
    expect(await screen.findByText('No team members yet')).toBeInTheDocument()
    first.unmount()
    vi.mocked(listTeam).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Broken.'))
    renderApp('/team/workload', 'EMPLOYEE')
    expect(await screen.findByText("We couldn't load the workload")).toBeInTheDocument()
  })
})
