import { Archive, ArrowLeft, Pencil, Trash2 } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import type { Task } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { PriorityBadge, StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { SuccessNotice } from '../../components/ui/ListControls'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { formatMinutes } from '../../utils/duration'
import { formatDateTime, STATUS_LABELS } from '../../utils/format'
import { FilesCard } from '../files/FilesCard'
import { TimeCard } from '../time/TimeCard'
import { CommentsCard } from './CommentsCard'
import { DependenciesCard } from './DependenciesCard'
import { useDeleteTask, useTask, useTaskHistory } from './queries'
import { DueDate, TaskFlags, TaskStatusSelect } from './TaskBits'
import { TaskFormDialog } from './TaskFormDialog'
import { describeEvent } from './taskHistory'

/** FR-05/FR-06: one task with its details, comments and history. What you can do is decided by the server. */
export function TaskDetailPage() {
  const { taskId } = useParams()
  const id = Number(taskId)
  const location = useLocation()
  const [notice, setNotice] = useState<string | null>((location.state as { notice?: string } | null)?.notice ?? null)
  const task = useTask(id)

  if (!Number.isInteger(id) || id <= 0) return <TaskNotFound />
  if (task.isPending) return <LoadingState label="Loading task…" />
  if (task.isError) {
    if (task.error instanceof ApiError && task.error.status === 404) return <TaskNotFound />
    return <ErrorState title="Could not load the task" message={task.error.message} onRetry={() => void task.refetch()} />
  }

  return (
    <>
      <BackLink />
      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />
      <TaskHeader task={task.data} onNotice={setNotice} />
      {/* grid-cols-1 = minmax(0, 1fr): keeps long text and tables inside the viewport on phones */}
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
        <div className="flex min-w-0 flex-col gap-6">
          <Card aria-labelledby="description-title">
            <CardHeader title="Description" titleId="description-title" />
            {task.data.description ? (
              <p className="text-sm break-words whitespace-pre-line text-ink">{task.data.description}</p>
            ) : (
              <p className="text-sm text-ink-subtle">No description.</p>
            )}
          </Card>
          <DependenciesCard task={task.data} />
          <FilesCard owner={{ kind: 'tasks', id: task.data.id }} canAdd={task.data.canComment} />
          <CommentsCard task={task.data} />
        </div>
        <div className="flex min-w-0 flex-col gap-6">
          <DetailsCard task={task.data} onNotice={setNotice} />
          <TimeCard task={task.data} />
          <HistoryCard taskId={task.data.id} />
        </div>
      </div>
    </>
  )
}

function BackLink() {
  return (
    <Link to="/tasks" className="mb-4 inline-flex items-center gap-1.5 text-sm font-medium text-ink-muted hover:text-ink">
      <ArrowLeft className="h-4 w-4" aria-hidden="true" />
      All tasks
    </Link>
  )
}

/** Shown both for missing tasks and for tasks the user may not see — the server does not distinguish. */
function TaskNotFound() {
  return (
    <>
      <BackLink />
      <EmptyState
        title="Task not found"
        description="It may have been deleted, or it belongs to a project you are not a member of."
      />
    </>
  )
}

function TaskHeader({ task, onNotice }: { task: Task; onNotice: (message: string) => void }) {
  const navigate = useNavigate()
  const [editing, setEditing] = useState(false)
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const remove = useDeleteTask()

  const doDelete = async () => {
    try {
      await remove.mutateAsync(task.id)
      navigate('/tasks', { state: { notice: `Task "${task.title}" was deleted.` } })
    } catch (e) {
      setConfirmDelete(false)
      setError(e instanceof ApiError ? e.message : 'Could not delete the task.')
    }
  }

  return (
    <div className="mb-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          <h1 className="text-2xl font-semibold tracking-tight break-words text-ink">{task.title}</h1>
          <div className="mt-2 flex flex-wrap items-center gap-2 text-sm text-ink-muted">
            <StatusBadge status={task.status} />
            <PriorityBadge priority={task.priority} />
            <span>
              in{' '}
              <Link to={`/projects/${task.project.id}`} className="font-medium text-brand-600 hover:underline">
                {task.project.name}
              </Link>
            </span>
            <TaskFlags task={task} />
          </div>
        </div>
        {task.canEdit && (
          <div className="flex flex-wrap gap-2">
            <Button variant="secondary" icon={<Pencil className="h-4 w-4" />} onClick={() => setEditing(true)}>
              Edit
            </Button>
            <Button variant="secondary" icon={<Trash2 className="h-4 w-4" />} onClick={() => setConfirmDelete(true)}>
              Delete
            </Button>
          </div>
        )}
      </div>

      {error && (
        <div role="alert" className="mt-4 rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
          {error}
        </div>
      )}
      {task.projectArchived && (
        <div className="mt-4 flex items-center gap-2 rounded-lg border border-warning/50 bg-warning/10 px-3 py-2 text-sm text-ink">
          <Archive className="h-4 w-4 shrink-0 text-serious" aria-hidden="true" />
          This task's project is archived, so the task is read-only.
        </div>
      )}

      {editing && (
        <TaskFormDialog
          key={task.id}
          task={task}
          onClose={() => setEditing(false)}
          onSaved={() => {
            setEditing(false)
            onNotice('Task details were saved.')
          }}
        />
      )}
      <ConfirmDialog
        open={confirmDelete}
        title={`Delete "${task.title}"?`}
        message="The task disappears from every list and board. Its history is kept for auditing."
        confirmLabel="Delete"
        destructive
        loading={remove.isPending}
        onConfirm={() => void doDelete()}
        onCancel={() => setConfirmDelete(false)}
      />
    </div>
  )
}

function DetailsCard({ task, onNotice }: { task: Task; onNotice: (message: string) => void }) {
  return (
    <Card aria-labelledby="details-title">
      <CardHeader title="Details" titleId="details-title" />
      <dl className="grid grid-cols-[auto_minmax(0,1fr)] items-center gap-x-6 gap-y-3 text-sm">
        <Detail label="Status">
          {task.canChangeStatus ? (
            <TaskStatusSelect task={task} onChanged={(s) => onNotice(`Status changed to ${STATUS_LABELS[s]}.`)} />
          ) : (
            <StatusBadge status={task.status} />
          )}
        </Detail>
        <Detail label="Assignee">
          {task.assignee ? (
            <span className="flex items-center gap-2">
              <Avatar name={task.assignee.fullName} size="sm" />
              {task.assignee.fullName}
            </span>
          ) : (
            <span className="text-ink-subtle">Unassigned</span>
          )}
        </Detail>
        <Detail label="Priority">
          <PriorityBadge priority={task.priority} />
        </Detail>
        <Detail label="Due">
          <DueDate task={task} />
        </Detail>
        <Detail label="Estimate">
          {task.estimatedMinutes ? formatMinutes(task.estimatedMinutes) : <span className="text-ink-subtle">None</span>}
        </Detail>
        {task.recurringTaskId && (
          <Detail label="Repeats">
            <Link to={`/tasks/recurring?projectId=${task.project.id}`} className="font-medium text-brand-600 hover:underline">
              Created by a recurring task
            </Link>
          </Detail>
        )}
        <Detail label="Reporter">{task.reporter.fullName}</Detail>
        <Detail label="Created">{formatDateTime(task.createdAt)}</Detail>
        <Detail label="Updated">{formatDateTime(task.updatedAt)}</Detail>
        {task.completedAt && <Detail label="Completed">{formatDateTime(task.completedAt)}</Detail>}
      </dl>
    </Card>
  )
}

function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-ink-muted">{label}</dt>
      <dd className="min-w-0 break-words text-ink">{children}</dd>
    </>
  )
}

function HistoryCard({ taskId }: { taskId: number }) {
  const history = useTaskHistory(taskId)
  return (
    <Card aria-labelledby="history-title">
      <CardHeader title="History" titleId="history-title" />
      {history.isPending ? (
        <LoadingState label="Loading history…" />
      ) : history.isError ? (
        <ErrorState title="Could not load history" message={history.error.message} onRetry={() => void history.refetch()} />
      ) : (
        <ol className="flex flex-col gap-3 border-l border-line pl-4">
          {[...history.data].reverse().map((e) => (
            <li key={e.id} className="text-sm">
              <p className="break-words text-ink">
                <span className="font-medium">{e.actor.fullName}</span> {describeEvent(e)}
              </p>
              <time dateTime={e.createdAt} className="text-xs text-ink-muted">
                {formatDateTime(e.createdAt)}
              </time>
            </li>
          ))}
        </ol>
      )}
    </Card>
  )
}
