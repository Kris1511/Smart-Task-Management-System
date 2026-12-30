import { Cell, Pie, PieChart, Tooltip } from 'recharts'
import { TASK_PRIORITIES, type PriorityCount } from '../../api/types'
import { PRIORITY_COLORS } from '../../config/chartColors'
import { percentOf, PRIORITY_LABELS } from '../../utils/format'

/** Donut of open tasks by priority (darker = more urgent), with a text legend carrying every value. */
export function PriorityChart({ distribution }: { distribution: PriorityCount[] }) {
  const counts = new Map(distribution.map((d) => [d.priority, d.count]))
  // Highest priority first, so the legend reads top-down by importance.
  const rows = [...TASK_PRIORITIES].reverse().map((priority) => ({
    priority,
    name: PRIORITY_LABELS[priority],
    count: counts.get(priority) ?? 0,
  }))
  const total = rows.reduce((sum, r) => sum + r.count, 0)

  if (total === 0) {
    return <p className="py-6 text-center text-sm text-ink-muted">No open tasks.</p>
  }

  const summary = rows.map((r) => `${r.name} ${r.count}`).join(', ')

  return (
    <div className="flex flex-col items-center gap-5 sm:flex-row xl:flex-col">
      <div className="chart-sweep relative" role="img" aria-label={`Open tasks by priority, ${total} total: ${summary}`}>
        <PieChart width={184} height={184}>
          <Pie
            data={rows.filter((r) => r.count > 0)}
            dataKey="count"
            nameKey="name"
            innerRadius={58}
            outerRadius={88}
            paddingAngle={2}
            cornerRadius={4}
            startAngle={90}
            endAngle={-270}
            stroke="none"
            isAnimationActive={false}
          >
            {rows
              .filter((r) => r.count > 0)
              .map((r) => (
                <Cell key={r.priority} fill={PRIORITY_COLORS[r.priority]} />
              ))}
          </Pie>
          <Tooltip
            formatter={(value, name) => [`${value} tasks (${percentOf(Number(value), total)}%)`, name]}
            contentStyle={{ borderRadius: 14, border: '1px solid #e2e2e3', fontSize: 12 }}
          />
        </PieChart>
        <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center" aria-hidden="true">
          <span className="text-3xl font-semibold tracking-tight text-ink">{total}</span>
          <span className="text-xs text-ink-muted">open tasks</span>
        </div>
      </div>

      <ul className="grid w-full grid-cols-2 gap-x-4 gap-y-2 sm:max-w-xs xl:max-w-none" aria-label="Priority legend">
        {rows.map((r) => (
          <li key={r.priority} className="flex items-center gap-2 text-sm">
            <span aria-hidden="true" className="h-2.5 w-2.5 shrink-0 rounded-full" style={{ backgroundColor: PRIORITY_COLORS[r.priority] }} />
            <span className="text-ink-muted">{r.name}</span>
            <span className="ml-auto font-medium text-ink tabular-nums">{r.count}</span>
          </li>
        ))}
      </ul>
    </div>
  )
}
