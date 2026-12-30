import { Plus, X } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import type { Task, TaskLink } from '../../api/types'
import { StatusBadge } from '../../components/ui/Badge'
import { Button, IconButton } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { AddDependencyDialog } from './AddDependencyDialog'
import { useRemoveDependency, useTaskDependencies } from './queries'

/** What must be done before this task, and what waits for it. Project managers change the first list. */
export function DependenciesCard({ task }: { task: Task }) {
  const dependencies = useTaskDependencies(task.id)
  const remove = useRemoveDependency()
  const [adding, setAdding] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const doRemove = async (link: TaskLink) => {
    setError(null)
    try {
      await remove.mutateAsync({ taskId: task.id, predecessorId: link.id })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not remove the dependency.')
    }
  }

  return (
    <Card aria-labelledby="dependencies-title">
      <CardHeader
        title="Dependencies"
        titleId="dependencies-title"
        subtitle="A task can be done once everything it waits for is done."
        actions={
          task.canEdit &&
          task.status !== 'DONE' &&
          dependencies.data && (
            <Button size="sm" variant="secondary" icon={<Plus className="h-3.5 w-3.5" aria-hidden="true" />} onClick={() => setAdding(true)}>
              Add
            </Button>
          )
        }
      />
      {error && (
        <p role="alert" className="mb-3 text-sm text-critical-ink">
          {error}
        </p>
      )}
      {dependencies.isPending ? (
        <LoadingState label="Loading dependencies…" />
      ) : dependencies.isError ? (
        <ErrorState title="Could not load dependencies" message={dependencies.error.message} onRetry={() => void dependencies.refetch()} />
      ) : (
        <div className="grid gap-5 md:grid-cols-2">
          <LinkList
            title="Waits for"
            links={dependencies.data.waitsFor}
            empty="Nothing. Work can go ahead."
            removing={remove.isPending}
            onRemove={task.canEdit ? doRemove : undefined}
          />
          <LinkList title="Needed by" links={dependencies.data.neededBy} empty="No task waits for this one." />
        </div>
      )}
      {adding && dependencies.data && <AddDependencyDialog task={task} waitsFor={dependencies.data.waitsFor} onClose={() => setAdding(false)} />}
    </Card>
  )
}

function LinkList({ title, links, empty, removing, onRemove }: { title: string; links: TaskLink[]; empty: string; removing?: boolean; onRemove?: (link: TaskLink) => Promise<void> }) {
  return (
    <div className="min-w-0">
      <h3 className="mb-2 text-sm font-medium text-ink-muted">{title}</h3>
      {links.length === 0 ? (
        <p className="text-sm text-ink-subtle">{empty}</p>
      ) : (
        <ul aria-label={title} className="flex flex-col gap-2">
          {links.map((link) => (
            <li key={link.id} className="flex items-start gap-2 rounded-lg border border-line p-2.5">
              <div className="min-w-0 flex-1">
                <Link to={`/tasks/${link.id}`} className="text-sm font-medium break-words text-ink hover:text-brand-600 hover:underline">
                  {link.title}
                </Link>
                <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-ink-muted">
                  <StatusBadge status={link.status} />
                  {link.assignee?.fullName ?? 'Unassigned'}
                </div>
              </div>
              {onRemove && (
                <IconButton label={`Do not wait for ${link.title}`} className="h-7 w-7 shrink-0" disabled={removing} onClick={() => void onRemove(link)}>
                  <X className="h-4 w-4" />
                </IconButton>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
