import { Link } from 'react-router'
import type { DashboardInsights, ProjectEffort } from '../../api/types'
import { EFFORT_COLORS } from '../../config/chartColors'
import { formatDuration, formatMinutes } from '../../utils/duration'
import { describeEffort, effortRatio } from './effort'

const SERIES = [
  { key: 'estimated', name: 'Estimated', seconds: (p: ProjectEffort) => p.estimatedMinutes * 60 },
  { key: 'recorded', name: 'Recorded', seconds: (p: ProjectEffort) => p.trackedSeconds },
] as const

/** Estimated next to recorded time per project, with every value as text. */
export function EffortComparison({ effort: { total, projects } }: { effort: DashboardInsights['effort'] }) {
  const ratio = effortRatio(total)
  const leftOut = total.tasksLeftOut > 0 && (
    <p className="mt-4 text-xs text-ink-muted">
      {total.tasksLeftOut} completed {total.tasksLeftOut === 1 ? 'task is' : 'tasks are'} left out: no estimate or no recorded time.
    </p>
  )
  if (ratio === null) {
    return (
      <div className="py-6 text-center text-sm text-ink-muted">
        No completed task has both an estimate and recorded time yet.
        {leftOut}
      </div>
    )
  }

  const longest = Math.max(...projects.flatMap((p) => SERIES.map((s) => s.seconds(p))))
  return (
    <div>
      <p className="text-sm text-ink-muted">
        <span className="text-2xl font-semibold tracking-tight text-ink">{formatDuration(total.trackedSeconds)}</span> recorded for{' '}
        {formatMinutes(total.estimatedMinutes)} estimated: {describeEffort(ratio)}
      </p>
      <ul className="mt-3 flex gap-4 text-sm" aria-label="Legend">
        {SERIES.map((s) => (
          <li key={s.key} className="flex items-center gap-2 text-ink-muted">
            <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm" style={{ backgroundColor: EFFORT_COLORS[s.key] }} />
            {s.name}
          </li>
        ))}
      </ul>
      <ul className="mt-4 flex flex-col gap-4" aria-label="Estimated and recorded time by project">
        {projects.map((p) => (
          <li key={p.id} title={`${p.name}: ${describeEffort(effortRatio(p)!)}, ${p.tasks} ${p.tasks === 1 ? 'task' : 'tasks'}`}>
            <Link to={`/projects/${p.id}`} className="text-sm font-medium break-words text-ink hover:text-brand-600 hover:underline">
              {p.name}
            </Link>
            {SERIES.map((s) => (
              <div key={s.key} className="mt-1 flex items-center gap-3">
                <div aria-hidden="true" className="min-w-0 flex-1">
                  <div
                    className="h-2.5 min-w-1 origin-left animate-grow-x rounded-r-sm"
                    style={{ width: `${(s.seconds(p) / longest) * 100}%`, backgroundColor: EFFORT_COLORS[s.key] }}
                  />
                </div>
                <span className="w-24 shrink-0 text-right text-xs text-ink-muted tabular-nums">
                  <span className="sr-only">{s.name} </span>
                  {formatDuration(s.seconds(p))}
                </span>
              </div>
            ))}
          </li>
        ))}
      </ul>
      {leftOut}
    </div>
  )
}
