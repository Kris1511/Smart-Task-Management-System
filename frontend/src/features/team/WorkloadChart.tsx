import { AlertTriangle } from 'lucide-react'
import type { TeamMember } from '../../api/types'
import { WORKLOAD_COLORS } from '../../config/chartColors'

/** Open tasks per person as bars with a common scale; the overdue ones are a part of each bar. The table repeats every number. */
export function WorkloadChart({ rows }: { rows: TeamMember[] }) {
  const most = Math.max(...rows.map((r) => r.openTasks), 1)
  const share = (tasks: number) => `${(tasks / most) * 100}%`

  return (
    <figure aria-label="Open tasks per person">
      <ul className="mb-4 flex flex-wrap gap-x-5 gap-y-1 text-sm text-ink-muted" aria-label="Legend">
        <li className="flex items-center gap-2">
          <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm" style={{ backgroundColor: WORKLOAD_COLORS.onTime }} />
          Open, not overdue
        </li>
        <li className="flex items-center gap-2">
          <AlertTriangle className="h-3.5 w-3.5 text-critical" aria-hidden="true" />
          Overdue
        </li>
      </ul>
      <ul className="grid grid-cols-[minmax(0,9rem)_minmax(0,1fr)_auto] items-center gap-x-3 gap-y-2.5 text-sm sm:grid-cols-[minmax(0,13rem)_minmax(0,1fr)_auto]">
        {rows.map((r) => {
          const onTime = r.openTasks - r.overdueTasks
          const text = `${r.fullName}: ${r.openTasks} open, ${r.overdueTasks} of them overdue`
          return (
            <li key={r.userId} title={text} className="contents">
              <span className="truncate text-ink">{r.fullName}</span>
              <span aria-hidden="true" className="chart-wipe flex h-4 gap-0.5">
                {onTime > 0 && (
                  <span title={text} className="rounded-sm last:rounded-r" style={{ width: share(onTime), backgroundColor: WORKLOAD_COLORS.onTime }} />
                )}
                {r.overdueTasks > 0 && (
                  <span title={text} className="rounded-sm last:rounded-r" style={{ width: share(r.overdueTasks), backgroundColor: WORKLOAD_COLORS.overdue }} />
                )}
              </span>
              <span className="text-right text-ink tabular-nums">
                <span className="font-medium">{r.openTasks}</span>
                <span className="sr-only"> open</span>
                {r.overdueTasks > 0 && <span className="text-critical-ink"> · {r.overdueTasks} overdue</span>}
              </span>
            </li>
          )
        })}
      </ul>
    </figure>
  )
}
