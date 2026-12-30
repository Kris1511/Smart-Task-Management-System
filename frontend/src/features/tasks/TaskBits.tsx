import { AlertTriangle, Hourglass, Repeat } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import type { Task, TaskStatus } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { STATUS_LABELS, formatDate } from '../../utils/format'
import { statusChoices } from './taskStatus'
import { useStatusChange } from './useStatusChange'

/** Linked title with the project underneath. */
export function TaskTitle({ task, draggable }: { task: Pick<Task, 'id' | 'title' | 'project'>; draggable?: false }) {
  return (
    <div className="min-w-0">
      <Link to={`/tasks/${task.id}`} draggable={draggable} className="font-medium break-words text-ink hover:text-brand-600 hover:underline">
        {task.title}
      </Link>
      <p className="truncate text-xs text-ink-muted">{task.project.name}</p>
    </div>
  )
}

/** "Waits for 2 tasks" and "Recurring", where they apply. */
export function TaskFlags({ task }: { task: Pick<Task, 'openDependencies' | 'recurringTaskId'> }) {
  return (
    <>
      {task.openDependencies > 0 && (
        <Badge className="border-warning/50 bg-warning/10">
          <Hourglass className="h-3 w-3" aria-hidden="true" />
          Waits for {task.openDependencies} {task.openDependencies === 1 ? 'task' : 'tasks'}
        </Badge>
      )}
      {task.recurringTaskId && (
        <span title="Recurring task" className="inline-flex text-ink-muted">
          <Repeat className="h-3.5 w-3.5" aria-hidden="true" />
          <span className="sr-only">Recurring task</span>
        </span>
      )}
    </>
  )
}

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
 * decides through `canChangeStatus` and `allowedStatuses` and checks again). Errors are shown under the control.
 */
export function TaskStatusSelect({ task, onChanged }: { task: Task; onChanged?: (status: TaskStatus) => void }) {
  const [error, setError] = useState<string | null>(null)
  const { change, isPending, dialog } = useStatusChange({
    onChanged: (_task, status) => onChanged?.(status),
    onFailed: (_task, message) => setError(message),
  })

  return (
    <div>
      <select
        aria-label={`Status of ${task.title}`}
        value={task.status}
        disabled={isPending}
        onChange={(e) => {
          setError(null)
          void change(task, e.target.value as TaskStatus)
        }}
        className="h-8 max-w-full rounded-full border border-line bg-surface px-2.5 text-sm transition focus:border-brand-500 focus:ring-3 focus:ring-brand-500/15 focus:outline-none disabled:opacity-60"
      >
        {statusChoices(task).map((s) => (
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
      {dialog}
    </div>
  )
}
