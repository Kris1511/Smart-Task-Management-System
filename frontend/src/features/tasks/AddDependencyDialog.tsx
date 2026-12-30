import { useState } from 'react'
import { ApiError } from '../../api/client'
import type { Task, TaskLink } from '../../api/types'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { SearchInput } from '../../components/ui/ListControls'
import { Spinner } from '../../components/ui/Spinner'
import { useDebouncedValue } from '../../hooks/useDebouncedValue'
import { useAddDependency, useTasks } from './queries'

/** Pick a task of the same project that must be done first. Mount only while open. */
export function AddDependencyDialog({ task, waitsFor, onClose }: { task: Task; waitsFor: TaskLink[]; onClose: () => void }) {
  const add = useAddDependency()
  const [search, setSearch] = useState('')
  const q = useDebouncedValue(search.trim(), 300)
  const found = useTasks({ q: q || undefined, projectId: task.project.id, page: 0, size: 50, sort: 'title,asc' })
  const [error, setError] = useState<string | null>(null)

  const taken = new Set([task.id, ...waitsFor.map((t) => t.id)])
  const candidates = (found.data?.content ?? []).filter((t) => !taken.has(t.id))

  const choose = async (candidate: Task) => {
    setError(null)
    try {
      await add.mutateAsync({ taskId: task.id, predecessorId: candidate.id })
      onClose()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong. Please try again.')
    }
  }

  return (
    <Dialog open onClose={onClose} title="Wait for another task" description={`Choose a task in ${task.project.name} that must be done first.`}>
      <div className="flex flex-col gap-4">
        {error && (
          <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
            {error}
          </div>
        )}
        <SearchInput label="Search tasks in this project" value={search} onChange={setSearch} placeholder="Search by task title" />
        <div className="max-h-72 overflow-y-auto rounded-lg border border-line" aria-busy={found.isFetching || add.isPending || undefined}>
          {found.isPending ? (
            <div className="flex justify-center py-6 text-brand-500">
              <Spinner />
            </div>
          ) : found.isError ? (
            <p className="px-3 py-4 text-sm text-critical-ink">{found.error.message}</p>
          ) : candidates.length === 0 ? (
            <p className="px-3 py-4 text-sm text-ink-muted">{q ? 'No task matches that search.' : 'There is no other task to choose.'}</p>
          ) : (
            <ul aria-label="Tasks" className="divide-y divide-line">
              {candidates.map((t) => (
                <li key={t.id}>
                  <button
                    type="button"
                    disabled={add.isPending}
                    onClick={() => void choose(t)}
                    className="flex w-full items-center justify-between gap-3 px-3 py-2 text-left text-sm transition-colors hover:bg-page disabled:opacity-60"
                  >
                    <span className="min-w-0 break-words text-ink">{t.title}</span>
                    <StatusBadge status={t.status} />
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
        {found.data && found.data.totalElements > found.data.content.length && (
          <p className="text-xs text-ink-muted">Not every task is listed. Search for its title to find the others.</p>
        )}
        <div className="flex justify-end">
          <Button variant="secondary" onClick={onClose} disabled={add.isPending}>
            Cancel
          </Button>
        </div>
      </div>
    </Dialog>
  )
}
