import type { DashboardInsights } from '../../api/types'
import { WorkloadBadge } from '../../components/ui/Badge'
import { WORKLOAD_COLORS } from '../../config/chartColors'
import { percentOf, WORKLOAD_LABELS } from '../../utils/format'

/** How many people have which workload, from light to overloaded. */
export function WorkloadDistribution({ workload }: { workload: DashboardInsights['workload'] }) {
  const total = workload.reduce((sum, w) => sum + w.people, 0)
  if (total === 0) return <p className="py-6 text-center text-sm text-ink-muted">No team members in your projects yet.</p>
  return (
    <ul className="flex flex-col gap-4" aria-label="People by workload">
      {workload.map((w) => (
        <li key={w.status} title={`${WORKLOAD_LABELS[w.status]}: ${w.people} of ${total} people (${percentOf(w.people, total)}%)`}>
          <div className="mb-1.5 flex items-center justify-between gap-3 text-sm">
            <WorkloadBadge status={w.status} />
            <span className="font-medium text-ink tabular-nums">
              {w.people} {w.people === 1 ? 'person' : 'people'}
            </span>
          </div>
          <div aria-hidden="true" className="h-2 overflow-hidden rounded-full bg-page">
            <div
              className="h-full origin-left animate-grow-x rounded-full"
              style={{ width: `${(w.people / total) * 100}%`, backgroundColor: WORKLOAD_COLORS.onTime }}
            />
          </div>
        </li>
      ))}
    </ul>
  )
}
