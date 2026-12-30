import { Pencil, Trash2 } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import type { Task, TaskComment } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Button, IconButton } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ConfirmDialog, Dialog } from '../../components/ui/Dialog'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { useProjectMembers } from '../projects/queries'
import { splitMentions } from './mentions'
import { MentionTextArea } from './MentionTextArea'
import { useAddComment, useCommentVersions, useDeleteComment, useEditComment, useTaskComments } from './queries'

/** The discussion of a task. Who may change what comes from the server with each comment. */
export function CommentsCard({ task }: { task: Task }) {
  const { state } = useAuth()
  const comments = useTaskComments(task.id)
  const members = useProjectMembers(task.project.id, task.canComment)
  const people = (members.data ?? []).filter((m) => m.active && m.userId !== state.user?.id)
  const add = useAddComment()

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
            <CommentItem key={c.id} taskId={task.id} comment={c} people={people} />
          ))}
        </ol>
      )}

      {task.canComment && (
        <div className="mt-5 border-t border-line pt-4">
          <CommentForm label="Add a comment" submitLabel="Post comment" people={people} onSubmit={(body) => add.mutateAsync({ id: task.id, body })} />
        </div>
      )}
    </Card>
  )
}

type People = { userId: number; fullName: string }[]

interface CommentFormProps {
  label: string
  submitLabel: string
  people: People
  onSubmit: (body: string) => Promise<unknown>
  initial?: string
  /** For changing a comment; without it the field is emptied after posting. */
  onClose?: () => void
}

function CommentForm({ label, submitLabel, people, onSubmit, initial = '', onClose }: CommentFormProps) {
  const [body, setBody] = useState(initial)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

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
    setSaving(true)
    try {
      await onSubmit(text)
      setBody('')
      onClose?.()
    } catch (e) {
      setError(e instanceof ApiError ? (e.fieldErrors.body ?? e.message) : 'Could not save the comment.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-2">
      <MentionTextArea label={label} value={body} onChange={setBody} people={people} error={error ?? undefined} autoFocus={Boolean(onClose)} />
      <div className="flex justify-end gap-2">
        {onClose && (
          <Button variant="secondary" size="sm" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
        )}
        <Button type="submit" size="sm" loading={saving}>
          {submitLabel}
        </Button>
      </div>
    </form>
  )
}

function CommentItem({ taskId, comment: c, people }: { taskId: number; comment: TaskComment; people: People }) {
  const edit = useEditComment()
  const remove = useDeleteComment()
  const [open, setOpen] = useState<'edit' | 'delete' | 'versions' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const close = () => setOpen(null)

  const doDelete = async () => {
    setError(null)
    try {
      await remove.mutateAsync({ taskId, commentId: c.id })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not delete the comment.')
    }
    close()
  }

  return (
    <li className="flex gap-3">
      <Avatar name={c.author.fullName} size="sm" />
      <div className="min-w-0 flex-1">
        <div className="flex items-start justify-between gap-2">
          <div className="flex min-w-0 flex-wrap items-center gap-x-2 pt-1 text-sm">
            <span className="font-medium text-ink">{c.author.fullName}</span>
            <time dateTime={c.createdAt} className="text-xs text-ink-muted">
              {formatDateTime(c.createdAt)}
            </time>
            {c.editedAt && (
              <button
                type="button"
                onClick={() => setOpen('versions')}
                title={`Changed ${formatDateTime(c.editedAt)}`}
                className="text-xs text-ink-muted underline decoration-dotted underline-offset-2 hover:text-ink"
                aria-label={`Edited. Show earlier texts of the comment by ${c.author.fullName}`}
              >
                edited
              </button>
            )}
          </div>
          {open !== 'edit' && (c.canEdit || c.canDelete) && (
            <span className="flex shrink-0">
              {c.canEdit && (
                <IconButton label={`Edit the comment by ${c.author.fullName}`} className="h-7 w-7" onClick={() => setOpen('edit')}>
                  <Pencil className="h-3.5 w-3.5" />
                </IconButton>
              )}
              {c.canDelete && (
                <IconButton label={`Delete the comment by ${c.author.fullName}`} className="h-7 w-7" onClick={() => setOpen('delete')}>
                  <Trash2 className="h-3.5 w-3.5" />
                </IconButton>
              )}
            </span>
          )}
        </div>
        {open === 'edit' ? (
          <div className="mt-2">
            <CommentForm
              label="Edit your comment"
              submitLabel="Save"
              initial={c.body}
              people={people}
              onSubmit={(body) => edit.mutateAsync({ taskId, commentId: c.id, body })}
              onClose={close}
            />
          </div>
        ) : (
          <p className="mt-1 text-sm break-words whitespace-pre-line text-ink">
            {splitMentions(c.body, c.mentions.map((m) => m.name)).map((part, index) =>
              part.mention ? (
                <span key={index} className="rounded bg-page px-1 font-semibold">
                  {part.text}
                </span>
              ) : (
                part.text
              ),
            )}
          </p>
        )}
        {error && (
          <p role="alert" className="mt-1 text-sm text-critical-ink">
            {error}
          </p>
        )}
      </div>

      <ConfirmDialog
        open={open === 'delete'}
        title="Delete this comment?"
        message="Its text cannot be read any more by anybody. The task's history shows that a comment was deleted."
        confirmLabel="Delete"
        destructive
        loading={remove.isPending}
        onConfirm={() => void doDelete()}
        onCancel={close}
      />
      {open === 'versions' && <VersionsDialog taskId={taskId} commentId={c.id} onClose={close} />}
    </li>
  )
}

function VersionsDialog({ taskId, commentId, onClose }: { taskId: number; commentId: number; onClose: () => void }) {
  const versions = useCommentVersions(taskId, commentId)
  return (
    <Dialog open onClose={onClose} title="Earlier texts" description="What this comment said before it was changed, newest first.">
      {versions.isPending ? (
        <LoadingState label="Loading earlier texts…" />
      ) : versions.isError ? (
        <ErrorState title="Could not load the earlier texts" message={versions.error.message} onRetry={() => void versions.refetch()} />
      ) : (
        <ol className="flex max-h-96 flex-col divide-y divide-line overflow-y-auto">
          {versions.data.map((v) => (
            <li key={v.writtenAt} className="py-3 text-sm">
              <time dateTime={v.writtenAt} className="text-xs text-ink-muted">
                {formatDateTime(v.writtenAt)}
              </time>
              <p className="mt-1 break-words whitespace-pre-line text-ink">{v.body}</p>
            </li>
          ))}
        </ol>
      )}
    </Dialog>
  )
}
