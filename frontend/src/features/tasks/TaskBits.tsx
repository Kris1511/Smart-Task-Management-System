import { AlertTriangle } from 'lucide-react'
import { useState } from 'react'
import { ApiError } from '../../api/client'
import { TASK_STATUSES, type Task, type TaskStatus } from '../../api/types'
import { STATUS_LABELS, formatDate } from '../../utils/format'
import { useChangeTaskStatus } from './queries'

/** Due date, flagged with an icon and the word "Overdue" (never colour alone). */
export function DueDate({ task }: { task: Pick<Task, 'dueAt' | 'overdue'> }) {
  if (!task.dueAt) return <span className="text-ink-subtle">No due date</span>
  if (!task.overdue) return <span className="whitespace-nowrap">{formatDate(task.dueAt)}</span>
  return (
    <span className="inline-flex items-center gap-1 whitespace-nowrap font-medium text-critical-ink">
      <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
      {formatDate(task.dueAt)}
      <span className="sr-only sm:not-sr-only">· Overdue</span>
    </span>
  )
}

/**
 * Inline status picker for people allowed to change it (assignee or project managers — the server
 * decides through `canChangeStatus` and checks again). Errors are shown under the control.
 */
export function TaskStatusSelect({ task, onChanged }: { task: Task; onChanged?: (status: TaskStatus) => void }) {
  const change = useChangeTaskStatus()
  const [error, setError] = useState<string | null>(null)

  const onChange = async (status: TaskStatus) => {
    setError(null)
    try {
      await change.mutateAsync({ id: task.id, status })
      onChanged?.(status)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not change the status.')
    }
  }

  return (
    <div>
      <select
        aria-label={`Status of ${task.title}`}
        value={task.status}
        disabled={change.isPending}
        onChange={(e) => void onChange(e.target.value as TaskStatus)}
        className="h-8 max-w-full rounded-lg border border-line bg-surface px-2 text-sm focus:ring-2 focus:ring-brand-500/30 focus:outline-none disabled:opacity-60"
      >
        {TASK_STATUSES.map((s) => (
          <option key={s} value={s}>
            {STATUS_LABELS[s]}
          </option>
        ))}
      </select>
      {error && (
        <p role="alert" className="mt-1 text-xs text-critical-ink">
          {error}
        </p>
      )}
    </div>
  )
}
