import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { getMyTime } from '../../api/timeTracking'
import type { MyTime, TimeEntry } from '../../api/types'
import { testTimeEntry } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
import { setWeekStart } from '../../utils/devicePreferences'
import './MyTimePage'

vi.mock('../../api/tasks', () => ({ listTasks: vi.fn() }))

const mine = (entries: TimeEntry[]): MyTime => ({
  from: '',
  to: '',
  trackedSeconds: entries.reduce((sum, e) => sum + (e.seconds ?? 0), 0),
  entries,
})
/** An entry on a day of December 2026, local time. */
const on = (id: number, day: number, hour: number, seconds: number, overrides: Partial<TimeEntry> = {}) => {
  const start = new Date(2026, 11, day, hour)
  return testTimeEntry(id, { startedAt: start.toISOString(), endedAt: new Date(start.getTime() + seconds * 1000).toISOString(), seconds, ...overrides })
}

beforeEach(() => {
  setWeekStart(1)
  vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 11, 18, 10, 0) }) // a Friday
  vi.mocked(getMyTime).mockReset()
})
afterEach(() => vi.useRealTimers())

describe('MyTimePage', () => {
  it('lists the week by day, newest first, with totals', async () => {
    vi.mocked(getMyTime).mockResolvedValue(
      mine([on(3, 18, 9, 1800), on(2, 16, 14, 3600, { task: null, canEdit: false, canDelete: false }), on(1, 16, 9, 5400)]),
    )
    renderApp('/tasks/time', 'EMPLOYEE')
    const wednesday = await screen.findByRole('region', { name: /^Wednesday,? 16 December$/ })
    expect(getMyTime).toHaveBeenCalledWith(new Date(2026, 11, 14).toISOString(), new Date(2026, 11, 21).toISOString())
    expect(screen.getByText('3 h recorded')).toBeInTheDocument()
    expect(within(wednesday).getByRole('heading')).toHaveTextContent('2 h 30 min')
    expect(within(wednesday).getByRole('link', { name: 'Build login page' })).toHaveAttribute('href', '/tasks/7')
    expect(within(wednesday).getByText(/deleted or that you can no longer see/i)).toBeInTheDocument()
    const days = screen.getAllByRole('heading', { level: 3 }).map((h) => h.textContent)
    expect(days).toHaveLength(2)
    expect(days[0]).toMatch(/^Friday,? 18 December30 min$/)
    expect(days[1]).toMatch(/^Wednesday,? 16 December2 h 30 min$/)
    expect(screen.getByRole('button', { name: 'Next week' })).toBeDisabled()
  })

  it('goes back week by week, keeps the week in the address, and returns to this week', async () => {
    vi.mocked(getMyTime).mockResolvedValue(mine([]))
    const { router } = renderApp('/tasks/time', 'EMPLOYEE')
    expect(await screen.findByText('No time recorded in this week')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Previous week' }))
    await waitFor(() => expect(getMyTime).toHaveBeenLastCalledWith(new Date(2026, 11, 7).toISOString(), new Date(2026, 11, 14).toISOString()))
    expect(router.state.location.search).toBe('?week=2026-12-07')
    await userEvent.click(screen.getByRole('button', { name: 'This week' }))
    expect(router.state.location.search).toBe('')
    expect(screen.queryByRole('button', { name: 'This week' })).not.toBeInTheDocument()
  })

  it('shows an error with a retry', async () => {
    vi.mocked(getMyTime).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Server error.')).mockResolvedValueOnce(mine([on(1, 16, 9, 5400)]))
    renderApp('/tasks/time?week=2026-12-14', 'EMPLOYEE')
    expect(await screen.findByText('Could not load your time')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('1 h 30 min recorded')).toBeInTheDocument()
  })
})
