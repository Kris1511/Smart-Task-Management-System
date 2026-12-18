import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjects } from '../../api/projects'
import { listTasks } from '../../api/tasks'
import type { Page, Task } from '../../api/types'
import { testProject, testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import { dueDateToInstant } from '../../utils/format'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({
  listTasks: vi.fn(),
  getTask: vi.fn(() => new Promise(() => {})),
  listTaskComments: vi.fn(() => new Promise(() => {})),
  listTaskHistory: vi.fn(() => new Promise(() => {})),
}))

function page(content: Task[], total = content.length): Page<Task> {
  return { content, page: 0, size: 100, totalElements: total, totalPages: 1 }
}

/** Due at the end of that local day, as the task form stores it. */
const due = (isoDate: string) => dueDateToInstant(isoDate)

beforeEach(() => {
  vi.mocked(listTasks).mockReset()
  vi.mocked(listProjects).mockResolvedValue({ content: [testProject(1), testProject(2)], page: 0, size: 100, totalElements: 2, totalPages: 1 })
  localStorage.setItem('taskflow.weekStart', '1')
})
afterEach(() => localStorage.clear())

function day(name: RegExp) {
  return screen.getByRole('listitem', { name })
}

describe('CalendarPage', () => {
  it('shows the month with each task on its local due day, linked to the task', async () => {
    vi.mocked(listTasks).mockResolvedValue(
      page([testTask(7, { title: 'Ship release', dueAt: due('2026-12-18'), priority: 'HIGH' })]),
    )
    renderApp('/calendar?date=2026-12-18', 'EMPLOYEE')

    expect(await screen.findByRole('heading', { level: 2, name: 'December 2026' })).toBeInTheDocument()
    const friday = await waitFor(() => day(/18 December, 1 task/))
    expect(within(friday).getByRole('link', { name: /ship release, high priority, to do/i })).toHaveAttribute('href', '/tasks/7')

    // The six-week grid from Monday 30 Nov to Sunday 10 Jan, local midnight to local midnight.
    const query = vi.mocked(listTasks).mock.calls[0][0]
    expect(new Date(query.dueFrom!).getTime()).toBe(new Date(2026, 10, 30).getTime())
    expect(new Date(query.dueTo!).getTime()).toBe(new Date(2027, 0, 11).getTime())
    expect(query).toMatchObject({ size: 100, sort: 'dueAt,asc', page: 0 })
  })

  it('collapses busy days and opens them in the day view', async () => {
    const tasks = [1, 2, 3, 4, 5].map((id) => testTask(id, { title: `Busy ${id}`, dueAt: due('2026-12-10') }))
    vi.mocked(listTasks).mockResolvedValue(page(tasks))
    const { router } = renderApp('/calendar?date=2026-12-18', 'EMPLOYEE')

    const busy = await waitFor(() => day(/10 December, 5 tasks/))
    expect(within(busy).getAllByRole('link')).toHaveLength(3)
    await userEvent.click(within(busy).getByRole('button', { name: /\+2 more/ }))

    await waitFor(() => expect(router.state.location.search).toContain('view=day'))
    expect(router.state.location.search).toContain('date=2026-12-10')
    expect(await screen.findByRole('link', { name: 'Busy 5' })).toBeInTheDocument()
  })

  it('moves by week in the week view', async () => {
    vi.mocked(listTasks).mockResolvedValue(page([]))
    const { router } = renderApp('/calendar?view=week&date=2026-12-18', 'EMPLOYEE')
    await screen.findByRole('heading', { level: 2, name: /14.*20 Dec 2026/ })
    await userEvent.click(screen.getByRole('button', { name: 'Next week' }))
    await waitFor(() => expect(router.state.location.search).toContain('date=2026-12-25'))
    expect(await screen.findByRole('heading', { level: 2, name: /21.*27 Dec 2026/ })).toBeInTheDocument()
  })

  it('starts weeks on Sunday when chosen in Settings', async () => {
    localStorage.setItem('taskflow.weekStart', '0')
    vi.mocked(listTasks).mockResolvedValue(page([]))
    renderApp('/calendar?view=week&date=2026-12-18', 'EMPLOYEE')
    expect(await screen.findByRole('heading', { level: 2, name: /13.*19 Dec 2026/ })).toBeInTheDocument()
  })

  it('filters to my tasks and can hide completed ones', async () => {
    vi.mocked(listTasks).mockResolvedValue(
      page([
        testTask(1, { title: 'Open one', dueAt: due('2026-12-18') }),
        testTask(2, { title: 'Done one', dueAt: due('2026-12-18'), status: 'DONE' }),
      ]),
    )
    renderApp('/calendar?view=day&date=2026-12-18', 'EMPLOYEE')
    expect(await screen.findByRole('link', { name: 'Done one' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('checkbox', { name: /show completed/i }))
    await waitFor(() => expect(screen.queryByRole('link', { name: 'Done one' })).not.toBeInTheDocument())
    expect(screen.getByRole('link', { name: 'Open one' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('checkbox', { name: /only tasks assigned to me/i }))
    await waitFor(() => expect(vi.mocked(listTasks).mock.lastCall?.[0]).toMatchObject({ assignee: 'me' }))
  })

  it('says so when a period has more tasks than it can show', async () => {
    vi.mocked(listTasks).mockResolvedValue(page([testTask(1, { dueAt: due('2026-12-18') })], 140))
    renderApp('/calendar?date=2026-12-18', 'EMPLOYEE')
    expect(await screen.findByText(/showing the first 1 of 140 tasks/i)).toBeInTheDocument()
  })

  it('shows an empty day and an error state with retry', async () => {
    vi.mocked(listTasks)
      .mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Tasks are unavailable.'))
      .mockResolvedValue(page([]))
    renderApp('/calendar?view=day&date=2026-12-18', 'EMPLOYEE')
    expect(await screen.findByText('Tasks are unavailable.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByText(/nothing is due on friday, 18 december/i)).toBeInTheDocument()
  })
})
