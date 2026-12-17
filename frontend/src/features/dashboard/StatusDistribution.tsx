import { Clock } from 'lucide-react'
import { TASK_STATUSES, type StatusCount, type TaskStatus } from '../../api/types'
import { STATUS_COLORS } from '../../config/chartColors'
import { percentOf, STATUS_LABELS } from '../../utils/format'

/** Near-black label on the yellow slot, white elsewhere (validated palette rule). */
const LABEL_INK: Partial<Record<TaskStatus, string>> = { DONE: '#0b0b0b' }
/** Below this share a block is too narrow for its printed percentage. */
const MIN_LABEL_SHARE = 8

/**
 * Tall segmented bar: one whole (all tasks) split by status, in workflow order.
 * Every value is also listed as text in the legend, so colour never carries meaning alone.
 */
export function StatusDistribution({ distribution, overdueTasks }: { distribution: StatusCount[]; overdueTasks: number }) {
  const counts = new Map(distribution.map((d) => [d.status, d.count]))
  const rows = TASK_STATUSES.map((status) => ({ status, count: counts.get(status) ?? 0 }))
  const total = rows.reduce((sum, r) => sum + r.count, 0)

  if (total === 0) {
    return <p className="py-6 text-center text-sm text-ink-muted">No tasks yet in your projects.</p>
  }

  const summary = rows.map((r) => `${STATUS_LABELS[r.status]} ${r.count} (${percentOf(r.count, total)}%)`).join(', ')

  return (
    <div>
      <div role="img" aria-label={`Task status distribution of ${total} tasks: ${summary}`} className="flex h-7 gap-0.5">
        {rows
          .filter((r) => r.count > 0)
          .map((r) => {
            const share = percentOf(r.count, total)
            return (
              <div
                key={r.status}
                title={`${STATUS_LABELS[r.status]}: ${r.count} tasks (${share}%)`}
                className="flex min-w-1 items-center rounded px-2 text-xs font-semibold"
                style={{
                  flexGrow: r.count,
                  flexBasis: 0,
                  backgroundColor: STATUS_COLORS[r.status],
                  color: LABEL_INK[r.status] ?? '#ffffff',
                }}
              >
                {share >= MIN_LABEL_SHARE && `${share}%`}
              </div>
            )
          })}
      </div>

      <ul className="mt-4 grid grid-cols-1 gap-x-6 gap-y-2 min-[440px]:grid-cols-2 lg:grid-cols-3" aria-label="Task status legend">
        {rows.map((r) => (
          <li key={r.status} className="flex items-center gap-2 text-sm">
            <span aria-hidden="true" className="h-2.5 w-2.5 shrink-0 rounded-sm" style={{ backgroundColor: STATUS_COLORS[r.status] }} />
            <span className="text-ink-muted">{STATUS_LABELS[r.status]}</span>
            <span className="ml-auto font-medium text-ink tabular-nums">{r.count}</span>
            <span className="w-10 text-right text-xs text-ink-muted tabular-nums">{percentOf(r.count, total)}%</span>
          </li>
        ))}
        <li className="flex items-center gap-2 text-sm">
          <Clock className="h-3.5 w-3.5 shrink-0 text-critical" aria-hidden="true" />
          <span className="text-ink-muted">Overdue</span>
          <span className="ml-auto font-medium text-ink tabular-nums">{overdueTasks}</span>
          <span className="w-10" />
        </li>
      </ul>
    </div>
  )
}
