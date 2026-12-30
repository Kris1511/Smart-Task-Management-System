import { useCallback, useState, type DragEvent } from 'react'
import { TASK_STATUSES, type Task, type TaskStatus } from '../../api/types'
import { PriorityBadge, StatusBadge } from '../../components/ui/Badge'
import { Toast, type ToastMessage } from '../../components/ui/Toast'
import { cn } from '../../utils/cn'
import { STATUS_LABELS } from '../../utils/format'
import { DueDate, TaskFlags, TaskStatusSelect, TaskTitle } from './TaskBits'
import { useStatusChange } from './useStatusChange'

/**
 * Kanban board: one column per status. A card is dragged with the mouse, or moved with the menu on it, which also works
 * with a keyboard and on a touch screen.
 */
export function TaskBoard({ tasks, total }: { tasks: Task[]; total: number }) {
  const [picked, setPicked] = useState<Task | null>(null)
  // If somebody else moves the same card meanwhile, it leaves the pointer, and the browser reports no end of the drag.
  const dragged = picked && tasks.some((t) => t.id === picked.id && t.status === picked.status) ? picked : null
  const [over, setOver] = useState<TaskStatus | null>(null)
  /** Cards shown in their new column while the server saves; they go back if it refuses. */
  const [moves, setMoves] = useState<Record<number, TaskStatus>>({})
  const [toast, setToast] = useState<ToastMessage | null>(null)
  const dismissToast = useCallback(() => setToast(null), [])

  const statusChange = useStatusChange({
    onChanged: (task, status) => setToast({ tone: 'success', text: `“${task.title}” moved to ${STATUS_LABELS[status]}.` }),
    onFailed: (task, message) => setToast({ tone: 'error', text: `“${task.title}” was not moved. ${message}` }),
  })

  const move = async (task: Task, status: TaskStatus) => {
    setToast(null)
    setMoves((m) => ({ ...m, [task.id]: status }))
    await statusChange.change(task, status)
    setMoves((m) => Object.fromEntries(Object.entries(m).filter(([id]) => Number(id) !== task.id)))
  }

  const endDrag = () => {
    setPicked(null)
    setOver(null)
  }

  return (
    <>
      {total > tasks.length && (
        <p className="mb-4 rounded-lg border border-line bg-canvas px-3 py-2 text-sm text-ink-muted">
          Showing the first {tasks.length} of {total} tasks. Narrow the filters to see the rest.
        </p>
      )}
      {tasks.some((t) => t.canChangeStatus) && (
        <p className="mb-3 hidden text-sm text-ink-muted md:block">Drag a card to another column to change its status, or use the menu on the card.</p>
      )}
      <div className="stagger grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-5">
        {TASK_STATUSES.map((status) => {
          const column = tasks.filter((t) => (moves[t.id] ?? t.status) === status)
          const accepts = dragged !== null && dragged.allowedStatuses.includes(status)
          return (
            <section
              key={status}
              aria-label={`${STATUS_LABELS[status]} (${column.length})`}
              onDragOver={(e) => {
                if (!accepts) return
                e.preventDefault() // allows the drop
                e.dataTransfer.dropEffect = 'move'
                if (over !== status) setOver(status)
              }}
              onDragLeave={(e) => {
                if (over === status && !e.currentTarget.contains(e.relatedTarget as Node | null)) setOver(null)
              }}
              onDrop={(e) => {
                if (!accepts) return
                e.preventDefault()
                endDrag()
                void move(dragged, status)
              }}
              className={cn(
                'min-w-0 animate-rise rounded-xl bg-canvas p-3 transition-[opacity,box-shadow,background-color] duration-200',
                accepts && 'ring-2 ring-brand-500/25',
                accepts && over === status && 'bg-brand-100 ring-brand-500',
                dragged && !accepts && dragged.status !== status && 'opacity-50',
              )}
            >
              <h3 className="mb-3 flex items-center justify-between text-sm font-semibold text-ink">
                <StatusBadge status={status} />
                <span className="text-ink-muted tabular-nums">{column.length}</span>
              </h3>
              <ul className="flex flex-col gap-2">
                {column.map((t) => (
                  <TaskCard
                    key={t.id}
                    task={t}
                    saving={t.id in moves}
                    dragging={dragged?.id === t.id}
                    onDragStart={(e) => {
                      e.dataTransfer.effectAllowed = 'move'
                      e.dataTransfer.setData('text/plain', t.title) // Firefox starts no drag without data
                      setPicked(t)
                    }}
                    onDragEnd={endDrag}
                  />
                ))}
                {column.length === 0 && <li className="py-4 text-center text-xs text-ink-subtle">No tasks</li>}
              </ul>
            </section>
          )
        })}
      </div>
      {statusChange.dialog}
      <Toast message={toast} onDismiss={dismissToast} />
    </>
  )
}

interface TaskCardProps {
  task: Task
  saving: boolean
  dragging: boolean
  onDragStart: (event: DragEvent<HTMLLIElement>) => void
  onDragEnd: () => void
}

function TaskCard({ task, saving, dragging, onDragStart, onDragEnd }: TaskCardProps) {
  const movable = task.canChangeStatus && !saving
  return (
    <li
      draggable={movable || undefined}
      onDragStart={movable ? onDragStart : undefined}
      onDragEnd={onDragEnd}
      aria-busy={saving || undefined}
      className={cn(
        'rounded-lg bg-surface p-3 shadow-card transition duration-200 hover:-translate-y-0.5',
        movable && 'cursor-grab active:cursor-grabbing',
        dragging && 'opacity-40',
        saving && 'opacity-70',
      )}
    >
      <TaskTitle task={task} draggable={false} />
      <div className="mt-2 flex flex-wrap items-center gap-2 text-xs">
        <PriorityBadge priority={task.priority} />
        <DueDate task={task} />
        <TaskFlags task={task} />
      </div>
      <p className="mt-2 truncate text-xs text-ink-muted">{task.assignee?.fullName ?? 'Unassigned'}</p>
      {task.canChangeStatus && (
        <div className="mt-2">
          <TaskStatusSelect task={task} />
        </div>
      )}
    </li>
  )
}
