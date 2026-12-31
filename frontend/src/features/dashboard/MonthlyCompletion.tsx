import type { TrendPoint } from '../../api/types'
import { TREND_COLORS } from '../../config/chartColors'
import { parseISODate } from '../calendar/calendarDates'

function monthName(point: TrendPoint, style: 'short' | 'long'): string {
  const date = parseISODate(point.start)!
  return new Intl.DateTimeFormat(undefined, style === 'short' ? { month: 'short' } : { month: 'long', year: 'numeric' }).format(date)
}

/** Completed tasks per month. Every bar carries its number, so there is no axis to read it from. */
export function MonthlyCompletion({ months }: { months: TrendPoint[] }) {
  const most = Math.max(...months.map((m) => m.completed))
  if (most === 0) {
    return <p className="py-6 text-center text-sm text-ink-muted">No tasks were completed in the last {months.length} months.</p>
  }
  return (
    <ol className="flex h-64 gap-2" aria-label="Completed tasks per month">
      {months.map((month) => {
        const text = `${monthName(month, 'long')}: ${month.completed} completed, ${month.created} created`
        return (
          <li key={month.start} title={text} className="group flex min-w-0 flex-1 flex-col text-center">
            <span className="sr-only">{text}</span>
            <div aria-hidden="true" className="flex min-h-0 flex-1 flex-col items-center justify-end border-b border-line">
              <span className="mb-1 text-sm font-semibold text-ink tabular-nums">{month.completed}</span>
              <div
                className="w-full max-w-10 rounded-t-md transition-opacity group-hover:opacity-75"
                // 85 %: leaves room for the number above the highest bar.
                style={{ height: `${(month.completed / most) * 85}%`, backgroundColor: TREND_COLORS.completed }}
              />
            </div>
            <span aria-hidden="true" className="mt-2 truncate text-xs text-ink-muted">
              {monthName(month, 'short')}
            </span>
          </li>
        )
      })}
    </ol>
  )
}
