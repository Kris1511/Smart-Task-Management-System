import { percentOf } from '../../utils/format'

/**
 * Share of done tasks: a thin bar plus the numbers in text, so it never relies on the bar alone.
 * `compact` fits a table cell.
 */
export function ProgressBar({ done, total, compact = false }: { done: number; total: number; compact?: boolean }) {
  if (total === 0) return <span className="text-sm text-ink-subtle">No tasks</span>
  const percent = percentOf(done, total)
  return (
    <div className={compact ? 'w-32' : 'w-full'}>
      <div
        role="progressbar"
        aria-label="Tasks done"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        aria-valuetext={`${done} of ${total} tasks done`}
        className="h-2 overflow-hidden rounded-full bg-line"
      >
        <div className="h-full origin-left animate-grow-x rounded-full bg-brand-500" style={{ width: `${percent}%` }} />
      </div>
      <p className="mt-1 text-xs whitespace-nowrap text-ink-muted tabular-nums">
        {percent}% · {done}/{total} done
      </p>
    </div>
  )
}
