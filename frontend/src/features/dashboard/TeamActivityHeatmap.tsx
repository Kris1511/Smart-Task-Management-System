import { ArrowDownRight, ArrowUpRight } from 'lucide-react'
import { Fragment, useMemo, useState } from 'react'
import type { TeamActivity } from '../../api/types'
import { HEATMAP_RAMP } from '../../config/chartColors'
import { cn } from '../../utils/cn'
import { intensityStep } from './heatmap'

/** Working hours always shown, widened if activity falls outside them. */
const DEFAULT_FIRST_HOUR = 8
const DEFAULT_LAST_HOUR = 17

function parseLocalDate(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(y, m - 1, d)
}

function toIsoDate(date: Date): string {
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${m}-${d}`
}

function hourLabel(hour: number): string {
  return `${String(hour).padStart(2, '0')}:00`
}

export function TeamActivityHeatmap({ activity }: { activity: TeamActivity }) {
  const [hovered, setHovered] = useState<string | null>(null)

  const { days, hours, lookup, max, dailyTotals } = useMemo(() => {
    const days: Date[] = []
    for (let d = parseLocalDate(activity.from); d <= parseLocalDate(activity.to); d.setDate(d.getDate() + 1)) {
      days.push(new Date(d))
    }
    const lookup = new Map<string, number>()
    const dailyTotals = new Map<string, number>()
    let first = DEFAULT_FIRST_HOUR
    let last = DEFAULT_LAST_HOUR
    let max = 0
    for (const cell of activity.cells) {
      lookup.set(`${cell.date}|${cell.hour}`, cell.count)
      dailyTotals.set(cell.date, (dailyTotals.get(cell.date) ?? 0) + cell.count)
      if (cell.count > 0) {
        first = Math.min(first, cell.hour)
        last = Math.max(last, cell.hour)
      }
      max = Math.max(max, cell.count)
    }
    const hours = Array.from({ length: last - first + 1 }, (_, i) => first + i)
    return { days, hours, lookup, max, dailyTotals }
  }, [activity])

  const weekday = new Intl.DateTimeFormat(undefined, { weekday: 'short' })
  const longDate = new Intl.DateTimeFormat(undefined, { weekday: 'long', day: 'numeric', month: 'short' })
  const change = activity.changeVsPreviousPeriod

  const busiest = [...dailyTotals.entries()].sort((a, b) => b[1] - a[1])[0]
  const summary =
    `${activity.totalEvents} task events between ${activity.from} and ${activity.to}.` +
    (busiest ? ` Busiest day ${longDate.format(parseLocalDate(busiest[0]))} with ${busiest[1]} events.` : '')

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-baseline gap-3">
        <span className="text-4xl font-semibold tracking-tight text-ink">{activity.totalEvents.toLocaleString()}</span>
        <span className="text-sm text-ink-muted">task events</span>
        {change !== null && (
          <span
            className={cn(
              'inline-flex items-center gap-0.5 rounded-full px-2 py-0.5 text-xs font-medium',
              change >= 0 ? 'bg-good/10 text-good-ink' : 'bg-page text-ink-muted',
            )}
          >
            {change >= 0 ? <ArrowUpRight className="h-3 w-3" aria-hidden="true" /> : <ArrowDownRight className="h-3 w-3" aria-hidden="true" />}
            {change >= 0 ? '+' : ''}
            {Math.round(change * 100)}% vs previous week
          </span>
        )}
      </div>

      <div role="img" aria-label={summary} className="overflow-x-auto">
        <div
          className="grid gap-1"
          style={{ gridTemplateColumns: `2.75rem repeat(${days.length}, minmax(1.5rem, 1fr))` }}
          onMouseLeave={() => setHovered(null)}
        >
          {hours.map((hour, row) => (
            <Fragment key={hour}>
              <span className="pr-1 text-right text-[11px] leading-6 text-ink-muted tabular-nums">{hourLabel(hour)}</span>
              {days.map((day, column) => {
                const iso = toIsoDate(day)
                const count = lookup.get(`${iso}|${hour}`) ?? 0
                const detail = `${longDate.format(day)}, ${hourLabel(hour)} — ${count} ${count === 1 ? 'event' : 'events'}`
                return (
                  <span
                    key={iso}
                    title={detail}
                    onMouseEnter={() => setHovered(detail)}
                    className="h-6 animate-pop rounded-md transition-transform hover:scale-110"
                    style={{ backgroundColor: HEATMAP_RAMP[intensityStep(count, max)], animationDelay: `${(row + column) * 25}ms` }}
                  />
                )
              })}
            </Fragment>
          ))}
          <span />
          {days.map((day) => (
            <span key={toIsoDate(day)} className="pt-1 text-center text-[11px] text-ink-muted">
              {weekday.format(day)}
            </span>
          ))}
        </div>
      </div>

      <div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-xs text-ink-muted">
        <span aria-live="polite" className="min-h-4">
          {hovered ?? 'Hover a cell for details'}
        </span>
        <span className="flex items-center gap-1" aria-hidden="true">
          Less
          {HEATMAP_RAMP.map((color) => (
            <span key={color} className="h-3 w-3 rounded-sm" style={{ backgroundColor: color }} />
          ))}
          More
        </span>
      </div>
    </div>
  )
}

