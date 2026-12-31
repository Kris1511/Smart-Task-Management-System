import { useState } from 'react'
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { AnalyticsSummary, PeriodTotals, TrendPoint } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { TREND_COLORS } from '../../config/chartColors'
import { formatCalendarDate } from '../../utils/format'
import { parseISODate } from '../calendar/calendarDates'

type SeriesKey = keyof typeof TREND_COLORS
const SERIES: { key: SeriesKey; name: string }[] = [
  { key: 'created', name: 'Created' },
  { key: 'completed', name: 'Completed' },
]

const INK = '#1c1c1e'
const INK_MUTED = '#4c4c50'
const GRID = '#e2e2e3'
const SURFACE = '#ffffff'

function shortDate(isoDate: string): string {
  const date = parseISODate(isoDate)
  return date ? new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short' }).format(date) : isoDate
}

/** "18 Dec 2026" for a day, "1 Dec – 7 Dec 2026" for a week. */
function pointLabel(point: TrendPoint): string {
  return point.start === point.end ? formatCalendarDate(point.start) : `${shortDate(point.start)} – ${formatCalendarDate(point.end)}`
}

function TrendTooltip({ active, point }: { active?: boolean; point?: TrendPoint }) {
  if (!active || !point) return null
  return (
    <div className="rounded-lg border border-line bg-surface px-3 py-2 text-xs shadow-lg">
      <p className="mb-1 font-medium text-ink">{pointLabel(point)}</p>
      {SERIES.map((s) => (
        <p key={s.key} className="flex items-center gap-2 text-ink-muted">
          <span aria-hidden="true" className="h-2 w-2 rounded-full" style={{ backgroundColor: TREND_COLORS[s.key] }} />
          {s.name}
          <span className="ml-auto pl-4 font-medium text-ink tabular-nums">{point[s.key]}</span>
        </p>
      ))}
    </div>
  )
}

interface DotProps {
  cx?: number
  cy?: number
  index?: number
  value?: number
}

/**
 * Only the last point gets a dot (with a surface ring) and a direct label: name and value.
 * The higher line's label sits above its end and the lower one's below, so the two never overlap.
 */
function endDot(series: { key: SeriesKey; name: string }, lastIndex: number, labelAbove: boolean) {
  return ({ cx, cy, index, value }: DotProps) => {
    if (index !== lastIndex || cx === undefined || cy === undefined) return <g key={`${series.key}-${index}`} />
    return (
      <g key={`${series.key}-end`}>
        <circle cx={cx} cy={cy} r={4} fill={TREND_COLORS[series.key]} stroke={SURFACE} strokeWidth={2} />
        <text x={cx + 8} y={labelAbove ? cy - 4 : cy + 12} fontSize={12} fill={INK_MUTED}>
          {series.name}{' '}
          <tspan fill={INK} fontWeight={600}>
            {value}
          </tspan>
        </text>
      </g>
    )
  }
}

const tableColumns: Column<TrendPoint>[] = [
  { key: 'period', header: 'Period', render: (p) => pointLabel(p) },
  { key: 'created', header: 'Created', align: 'right', numeric: true, render: (p) => p.created },
  { key: 'completed', header: 'Completed', align: 'right', numeric: true, render: (p) => p.completed },
]

/** Tasks created vs completed per day or week. One y-axis (both are task counts), with a table view twin. */
export function TrendChart({
  data,
}: {
  data: Pick<AnalyticsSummary, 'trend' | 'granularity' | 'from' | 'to'> & { totals: Pick<PeriodTotals, 'created' | 'completed'> }
}) {
  const [asTable, setAsTable] = useState(false)
  const { trend, granularity, totals } = data

  if (totals.created === 0 && totals.completed === 0) {
    return <p className="py-6 text-center text-sm text-ink-muted">No tasks were created or completed in this period.</p>
  }

  const last = trend[trend.length - 1]
  const lastIndex = trend.length - 1
  const createdAbove = last.created >= last.completed
  const unit = granularity === 'DAY' ? 'day' : 'week'
  const summary = `Tasks created and completed per ${unit}, ${formatCalendarDate(data.from)} to ${formatCalendarDate(data.to)}: ${totals.created} created, ${totals.completed} completed.`

  return (
    <div>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <ul className="flex gap-4 text-sm" aria-label="Legend">
          {SERIES.map((s) => (
            <li key={s.key} className="flex items-center gap-2 text-ink-muted">
              <span aria-hidden="true" className="h-0.5 w-4 rounded-full" style={{ backgroundColor: TREND_COLORS[s.key] }} />
              {s.name}
            </li>
          ))}
        </ul>
        <Button variant="secondary" size="sm" aria-pressed={asTable} onClick={() => setAsTable((v) => !v)}>
          {asTable ? 'Show chart' : 'Show table'}
        </Button>
      </div>

      <p className="sr-only">{summary}</p>
      {asTable ? (
        <div className="max-h-80 overflow-y-auto">
          <DataTable caption={summary} columns={tableColumns} rows={trend} rowKey={(p) => p.start} />
        </div>
      ) : (
        <ResponsiveContainer className="chart-wipe" width="100%" height={260} initialDimension={{ width: 640, height: 260 }}>
          <LineChart data={trend} margin={{ top: 16, right: 104, bottom: 0, left: 0 }}>
            <CartesianGrid vertical={false} stroke={GRID} />
            <XAxis
              dataKey="start"
              tickFormatter={shortDate}
              tick={{ fontSize: 12, fill: INK_MUTED }}
              tickLine={false}
              axisLine={{ stroke: GRID }}
              minTickGap={24}
            />
            <YAxis allowDecimals={false} tick={{ fontSize: 12, fill: INK_MUTED }} tickLine={false} axisLine={false} width={36} />
            <Tooltip
              content={({ active, payload }) => <TrendTooltip active={active} point={payload?.[0]?.payload as TrendPoint | undefined} />}
              cursor={{ stroke: '#c2c2c2', strokeWidth: 1 }} isAnimationActive={false} />
            {SERIES.map((s) => (
              <Line
                key={s.key}
                dataKey={s.key}
                name={s.name}
                type="linear"
                stroke={TREND_COLORS[s.key]}
                strokeWidth={2}
                dot={endDot(s, lastIndex, s.key === 'created' ? createdAbove : !createdAbove)}
                activeDot={{ r: 4, stroke: SURFACE, strokeWidth: 2 }}
                isAnimationActive={false}
              />
            ))}
          </LineChart>
        </ResponsiveContainer>
      )}
    </div>
  )
}
