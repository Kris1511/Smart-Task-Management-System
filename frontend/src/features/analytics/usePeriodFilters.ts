import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { browserTimeZone } from '../../api/dashboard'
import type { PeriodQuery } from '../../api/types'
import { toISODate } from '../calendar/calendarDates'
import { resolvePeriod, type Period } from './period'

export interface PeriodFiltersState {
  period: Period
  projectId: number | undefined
  /** Null while the custom range is invalid: callers must not send a request. */
  query: PeriodQuery | null
  update: (changes: Record<string, string | null>) => void
}

/** Period and project filters kept in the URL (`period`, `from`, `to`, `project`), so a view can be bookmarked. */
export function usePeriodFilters(): PeriodFiltersState {
  const [params, setParams] = useSearchParams()
  // Read the clock once per visit, not on every render.
  const [today] = useState(() => toISODate(new Date()))
  const period = resolvePeriod(params, today)
  const projectId = Number(params.get('project')) || undefined

  const update = (changes: Record<string, string | null>) => {
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        for (const [key, value] of Object.entries(changes)) {
          if (value === null || value === '') next.delete(key)
          else next.set(key, value)
        }
        return next
      },
      { replace: true },
    )
  }

  const query = period.error ? null : { from: period.from, to: period.to, tz: browserTimeZone(), projectId }
  return { period, projectId, query, update }
}
