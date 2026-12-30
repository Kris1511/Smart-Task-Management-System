import { Pencil, Trash2 } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { ApiError } from '../../api/client'
import type { TimeEntry } from '../../api/types'
import { IconButton } from '../../components/ui/Button'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { formatDuration } from '../../utils/duration'
import { useDeleteTimeEntry } from './queries'
import { TimeEntryDialog } from './TimeEntryDialog'
import { formatPeriod } from './timeEntryValues'

/** One entry with what the person may do with it. `title` says whose it is, or on which task. */
export function TimeEntryItem({ entry, title, withDate }: { entry: TimeEntry; title: ReactNode; withDate?: boolean }) {
  const [editing, setEditing] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const remove = useDeleteTimeEntry()
  const length = entry.seconds === null ? 'Running' : formatDuration(entry.seconds)

  const doDelete = async () => {
    setError(null)
    try {
      await remove.mutateAsync(entry.id)
    } catch (e) {
      setConfirming(false)
      setError(e instanceof ApiError ? e.message : 'Could not delete the entry.')
    }
  }

  return (
    <li className="flex items-start gap-2 py-2.5 text-sm first:pt-0 last:pb-0">
      <div className="min-w-0 flex-1">
        <p className="flex flex-wrap items-baseline justify-between gap-x-3">
          <span className="min-w-0 break-words text-ink">{title}</span>
          <span className="font-medium whitespace-nowrap text-ink tabular-nums">{length}</span>
        </p>
        <p className="text-xs text-ink-muted">
          {formatPeriod(entry, { withDate })}
          {entry.manual && ' · entered by hand'}
        </p>
        {entry.note && <p className="mt-0.5 text-xs break-words text-ink">{entry.note}</p>}
        {error && (
          <p role="alert" className="mt-1 text-xs text-critical-ink">
            {error}
          </p>
        )}
      </div>
      {(entry.canEdit || entry.canDelete) && (
        <div className="flex shrink-0">
          {entry.canEdit && (
            <IconButton label={`Edit entry of ${length}`} className="h-7 w-7" onClick={() => setEditing(true)}>
              <Pencil className="h-3.5 w-3.5" />
            </IconButton>
          )}
          {entry.canDelete && (
            <IconButton label={`Delete entry of ${length}`} className="h-7 w-7" onClick={() => setConfirming(true)}>
              <Trash2 className="h-3.5 w-3.5" />
            </IconButton>
          )}
        </div>
      )}
      {editing && entry.task && (
        <TimeEntryDialog taskId={entry.task.id} taskTitle={entry.task.title} entry={entry} onClose={() => setEditing(false)} />
      )}
      {confirming && (
        <ConfirmDialog
          open
          title="Delete this time entry?"
          message={`${entry.person.fullName}, ${formatPeriod(entry)}. This cannot be undone.`}
          confirmLabel="Delete"
          destructive
          loading={remove.isPending}
          onConfirm={() => void doDelete()}
          onCancel={() => setConfirming(false)}
        />
      )}
    </li>
  )
}
