import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import type { TeamMember } from '../../api/types'
import { PriorityBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { SelectField } from '../../components/ui/FormField'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { formatMinutes } from '../../utils/duration'
import { WORKLOAD_LABELS } from '../../utils/format'
import { useReassignTasks, useTasks } from '../tasks/queries'
import { DueDate } from '../tasks/TaskBits'
import { useTeam } from './queries'

/** The most tasks the server moves at once. */
const MAX_TASKS = 50

interface MoveTasksDialogProps {
  /** Whose tasks are moved. */
  member: TeamMember
  projectId?: number
  onClose: () => void
  onMoved: (message: string) => void
}

/** Gives open tasks of one person to another member of the same projects. The server checks every rule again. */
export function MoveTasksDialog({ member, projectId, onClose, onMoved }: MoveTasksDialogProps) {
  const tasks = useTasks({ assignee: String(member.userId), open: true, projectId, page: 0, size: MAX_TASKS, sort: 'dueAt,asc' })
  // Those with the least to do come first.
  const team = useTeam({ page: 0, size: 100, sort: 'openTasks,asc' })
  const reassign = useReassignTasks()
  const [chosen, setChosen] = useState<ReadonlySet<number>>(new Set())
  const [target, setTarget] = useState('')
  const [error, setError] = useState<string | null>(null)

  const movable = (tasks.data?.content ?? []).filter((t) => t.canEdit)
  const selected = movable.filter((t) => chosen.has(t.id))
  const projectIds = [...new Set(selected.map((t) => t.project.id))]
  const candidates = (team.data?.content ?? []).filter(
    (p) => p.active && p.userId !== member.userId && projectIds.every((id) => p.projects.some((project) => project.id === id)),
  )
  const receiver = candidates.find((p) => String(p.userId) === target)

  const toggle = (id: number) =>
    setChosen((current) => {
      const next = new Set(current)
      if (!next.delete(id)) next.add(id)
      return next
    })

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setError(null)
    if (selected.length === 0) return setError('Choose at least one task.')
    if (!receiver) return setError('Choose who gets the tasks.')
    try {
      await reassign.mutateAsync({ taskIds: selected.map((t) => t.id), assigneeUserId: receiver.userId })
      onMoved(`${selected.length} ${selected.length === 1 ? 'task was' : 'tasks were'} moved from ${member.fullName} to ${receiver.fullName}.`)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong. Please try again.')
    }
  }

  return (
    <Dialog open onClose={onClose} title={`Move tasks of ${member.fullName}`} description="Open tasks in projects you manage.">
      {tasks.isPending || team.isPending ? (
        <LoadingState label="Loading tasks…" />
      ) : tasks.isError || team.isError ? (
        <ErrorState
          title="Could not load the tasks"
          message={(tasks.error ?? team.error)?.message ?? 'Please try again.'}
          onRetry={() => void Promise.all([tasks.refetch(), team.refetch()])}
        />
      ) : movable.length === 0 ? (
        <p className="text-sm text-ink-muted">There is no open task that you can move.</p>
      ) : (
        <form noValidate onSubmit={submit} className="flex flex-col gap-4">
          {error && (
            <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
              {error}
            </div>
          )}
          <fieldset>
            <legend className="mb-1.5 text-sm font-medium text-ink">
              Tasks <span className="font-normal text-ink-muted">({selected.length} chosen)</span>
            </legend>
            <ul className="max-h-72 divide-y divide-line overflow-y-auto rounded-lg border border-line px-3">
              {movable.map((t) => (
                <li key={t.id}>
                  <label className="flex cursor-pointer items-start gap-3 py-2.5 text-sm">
                    <input type="checkbox" checked={chosen.has(t.id)} onChange={() => toggle(t.id)} className="mt-0.5 h-4 w-4 shrink-0 accent-brand-500" />
                    <span className="min-w-0 flex-1">
                      <span className="block font-medium break-words text-ink">{t.title}</span>
                      <span className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-ink-muted">
                        {t.project.name}
                        <PriorityBadge priority={t.priority} />
                        {t.dueAt && <DueDate task={t} />}
                        {t.estimatedMinutes && formatMinutes(t.estimatedMinutes)}
                      </span>
                    </span>
                  </label>
                </li>
              ))}
            </ul>
            {tasks.data.totalElements > MAX_TASKS && (
              <p className="mt-1.5 text-xs text-ink-muted">
                These are the first {MAX_TASKS} of {tasks.data.totalElements} open tasks by due date.
              </p>
            )}
          </fieldset>
          <SelectField
            label="Give them to"
            required
            value={receiver ? target : ''}
            disabled={selected.length === 0}
            onChange={(e) => setTarget(e.target.value)}
            hint={
              selected.length === 0
                ? 'Choose tasks first.'
                : candidates.length === 0
                  ? 'Nobody else is a member of all these projects.'
                  : 'Active members of these projects; those with the least open tasks come first.'
            }
          >
            <option value="">Choose a person</option>
            {candidates.map((p) => (
              <option key={p.userId} value={p.userId}>
                {p.fullName} — {p.openTasks} open ({WORKLOAD_LABELS[p.workload]})
              </option>
            ))}
          </SelectField>
          <div className="mt-2 flex justify-end gap-2">
            <Button variant="secondary" onClick={onClose} disabled={reassign.isPending}>
              Cancel
            </Button>
            <Button type="submit" loading={reassign.isPending}>
              Move tasks
            </Button>
          </div>
        </form>
      )}
    </Dialog>
  )
}
