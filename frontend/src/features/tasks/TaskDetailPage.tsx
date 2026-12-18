import { Archive, ArrowLeft, Pencil, Trash2 } from 'lucide-react'
import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import type { Task } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { PriorityBadge, StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { TextAreaField } from '../../components/ui/FormField'
import { SuccessNotice } from '../../components/ui/ListControls'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime, STATUS_LABELS } from '../../utils/format'
import { useAddComment, useDeleteTask, useTask, useTaskComments, useTaskHistory } from './queries'
import { DueDate, TaskStatusSelect } from './TaskBits'
import { TaskFormDialog } from './TaskFormDialog'
import { describeEvent } from './taskHistory'

/** FR-08/FR-09: one task with its details, comments and history. What you can do is decided by the server. */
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
          <CommentsCard task={task.data} />
        </div>
        <div className="flex min-w-0 flex-col gap-6">
          <DetailsCard task={task.data} onNotice={setNotice} />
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

function CommentsCard({ task }: { task: Task }) {
  const comments = useTaskComments(task.id)
  const add = useAddComment()
  const [body, setBody] = useState('')
  const [error, setError] = useState<string | null>(null)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const text = body.trim()
    if (!text) {
      setError('Write a comment first.')
      return
    }
    if (text.length > 2000) {
      setError('Comments can be at most 2000 characters.')
      return
    }
    setError(null)
    try {
      await add.mutateAsync({ id: task.id, body: text })
      setBody('')
    } catch (e) {
      setError(e instanceof ApiError ? (e.fieldErrors.body ?? e.message) : 'Could not post the comment.')
    }
  }

  return (
    <Card aria-labelledby="comments-title">
      <CardHeader title="Comments" titleId="comments-title" />
      {comments.isPending ? (
        <LoadingState label="Loading comments…" />
      ) : comments.isError ? (
        <ErrorState title="Could not load comments" message={comments.error.message} onRetry={() => void comments.refetch()} />
      ) : comments.data.length === 0 ? (
        <p className="text-sm text-ink-subtle">No comments yet.</p>
      ) : (
        <ol className="flex flex-col gap-4">
          {comments.data.map((c) => (
            <li key={c.id} className="flex gap-3">
              <Avatar name={c.author.fullName} size="sm" />
              <div className="min-w-0 flex-1">
                <p className="text-sm">
                  <span className="font-medium text-ink">{c.author.fullName}</span>{' '}
                  <time dateTime={c.createdAt} className="text-xs text-ink-muted">
                    {formatDateTime(c.createdAt)}
                  </time>
                </p>
                <p className="mt-1 text-sm break-words whitespace-pre-line text-ink">{c.body}</p>
              </div>
            </li>
          ))}
        </ol>
      )}

      {task.canComment && (
        <form noValidate onSubmit={submit} className="mt-5 flex flex-col gap-2 border-t border-line pt-4">
          <TextAreaField label="Add a comment" name="comment" maxLength={2000} rows={3}
            value={body} onChange={(e) => setBody(e.target.value)} error={error ?? undefined} />
          <div className="flex justify-end">
            <Button type="submit" size="sm" loading={add.isPending}>
              Post comment
            </Button>
          </div>
        </form>
      )}
    </Card>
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
