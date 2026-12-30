import { Pause, Pencil, Play, Plus, Repeat, XCircle } from 'lucide-react'
import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import type { RecurringTask, RecurringTaskStatus } from '../../api/types'
import { Badge, PriorityBadge } from '../../components/ui/Badge'
import { Button, IconButton } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { FilterSelect, Pagination, SuccessNotice } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { formatCalendarDate } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { useProjects } from '../projects/queries'
import { TaskTabs } from '../tasks/TaskTabs'
import { useChangeRecurringTaskState, useRecurringTasks } from './queries'
import { RecurringTaskDialog } from './RecurringTaskDialog'
import { describeSchedule } from './schedule'

const PAGE_SIZE = 20

const STATUS_LABELS: Record<RecurringTaskStatus, string> = { ACTIVE: 'Active', PAUSED: 'Paused', ENDED: 'Ended' }

/** Tasks that are created again and again. Everybody in the project sees them; its managers change them. */
export function RecurringTasksPage() {
  const { hasRole } = useAuth()
  const canCreate = hasRole('ADMIN', 'PROJECT_MANAGER')
  const [params, setParams] = useSearchParams()
  const projectId = Number(params.get('projectId')) || undefined
  const includeEnded = params.get('ended') === '1'
  const page = Math.max(0, Number(params.get('page')) || 0)
  const rules = useRecurringTasks({ projectId, includeEnded: includeEnded || undefined, page, size: PAGE_SIZE })
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })

  const [creating, setCreating] = useState(false)
  const [editing, setEditing] = useState<RecurringTask | null>(null)
  const [ending, setEnding] = useState<RecurringTask | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const change = useChangeRecurringTaskState()

  const update = (changes: Record<string, string | null>, resetPage = true) => {
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        for (const [key, value] of Object.entries(changes)) {
          if (value) next.set(key, value)
          else next.delete(key)
        }
        if (resetPage) next.delete('page')
        return next
      },
      { replace: true },
    )
  }

  const act = async (rule: RecurringTask, action: 'pause' | 'resume' | 'end', done: string) => {
    setError(null)
    setNotice(null)
    try {
      await change.mutateAsync({ id: rule.id, action })
      setNotice(`“${rule.title}” ${done}`)
    } catch (e) {
      setError(`“${rule.title}”: ${e instanceof ApiError ? e.message : 'something went wrong. Please try again.'}`)
    }
    setEnding(null)
  }

  const columns: Column<RecurringTask>[] = [
    {
      key: 'title',
      header: 'Task',
      render: (r) => (
        <div className="max-w-xs">
          <p className="font-medium break-words text-ink">{r.title}</p>
          <p className="truncate text-xs text-ink-muted">{r.project.name}</p>
        </div>
      ),
    },
    {
      key: 'schedule',
      header: 'Repeats',
      render: (r) => (
        <>
          <p>{describeSchedule(r)}</p>
          {r.endDate && <p className="text-xs text-ink-muted">Until {formatCalendarDate(r.endDate)}</p>}
        </>
      ),
    },
    {
      key: 'next',
      header: 'Next due',
      className: 'whitespace-nowrap',
      render: (r) => (r.nextDate ? formatCalendarDate(r.nextDate) : <span className="text-ink-subtle">–</span>),
    },
    {
      key: 'assignee',
      header: 'Assignee',
      className: 'hidden md:table-cell',
      render: (r) => r.assignee?.fullName ?? <span className="text-ink-subtle">Unassigned</span>,
    },
    { key: 'priority', header: 'Priority', className: 'hidden lg:table-cell', render: (r) => <PriorityBadge priority={r.priority} /> },
    { key: 'status', header: 'Status', render: (r) => <Badge>{STATUS_LABELS[r.status]}</Badge> },
    {
      key: 'actions',
      header: <span className="sr-only">Actions</span>,
      align: 'right',
      render: (r) =>
        r.canEdit && (
          <div className="flex justify-end">
            <IconButton label={`Edit ${r.title}`} onClick={() => setEditing(r)}>
              <Pencil className="h-4 w-4" />
            </IconButton>
            {r.status === 'PAUSED' ? (
              <IconButton label={`Resume ${r.title}`} disabled={change.isPending} onClick={() => void act(r, 'resume', 'continues with its next date.')}>
                <Play className="h-4 w-4" />
              </IconButton>
            ) : (
              <IconButton label={`Pause ${r.title}`} disabled={change.isPending} onClick={() => void act(r, 'pause', 'is paused. No tasks are created until you resume it.')}>
                <Pause className="h-4 w-4" />
              </IconButton>
            )}
            <IconButton label={`End ${r.title}`} onClick={() => setEnding(r)}>
              <XCircle className="h-4 w-4" />
            </IconButton>
          </div>
        ),
    },
  ]

  return (
    <>
      <PageHeader
        title="Recurring tasks"
        description="Tasks that are created again and again, such as a weekly report."
        actions={
          canCreate && (
            <Button icon={<Plus className="h-4 w-4" />} onClick={() => setCreating(true)}>
              New recurring task
            </Button>
          )
        }
      />
      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />
      {error && (
        <div role="alert" className="mb-4 rounded-lg border border-critical/30 bg-surface px-3 py-2 text-sm text-critical-ink">
          {error}
        </div>
      )}
      <div className="mb-4 flex">
        <TaskTabs />
      </div>

      <Card aria-label="Recurring tasks">
        <div className="mb-4 flex flex-wrap items-end gap-4">
          <FilterSelect label="Project" value={projectId ? String(projectId) : ''} onChange={(v) => update({ projectId: v || null })}>
            <option value="">All projects</option>
            {projects.data?.content.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
            {projectId && projects.data && !projects.data.content.some((p) => p.id === projectId) && (
              <option value={projectId}>Project #{projectId}</option>
            )}
          </FilterSelect>
          <label className="flex h-10 items-center gap-2 text-sm text-ink">
            <input type="checkbox" className="h-4 w-4 accent-brand-500" checked={includeEnded} onChange={(e) => update({ ended: e.target.checked ? '1' : null })} />
            Show ended
          </label>
        </div>

        {rules.isPending ? (
          <LoadingState label="Loading recurring tasks…" />
        ) : rules.isError ? (
          <ErrorState title="Could not load recurring tasks" message={rules.error.message} onRetry={() => void rules.refetch()} />
        ) : rules.data.content.length === 0 ? (
          <EmptyState
            icon={<Repeat className="h-6 w-6" />}
            title={projectId ? 'No recurring tasks in this project' : 'No recurring tasks yet'}
            description={
              canCreate
                ? 'Create one for work that comes back every day, week or month.'
                : 'Your project managers can set up tasks that come back every day, week or month.'
            }
          />
        ) : (
          <div aria-busy={rules.isFetching || undefined} className={rules.isPlaceholderData ? 'opacity-60 transition-opacity' : undefined}>
            <DataTable caption="Recurring tasks" columns={columns} rows={rules.data.content} rowKey={(r) => r.id} />
            <Pagination
              page={rules.data.page}
              size={rules.data.size}
              total={rules.data.totalElements}
              totalPages={rules.data.totalPages}
              onPage={(p) => update({ page: p > 0 ? String(p) : null }, false)}
            />
          </div>
        )}
      </Card>

      {(creating || editing) && (
        <RecurringTaskDialog
          key={editing?.id ?? 'new'}
          rule={editing ?? undefined}
          projectId={projectId}
          onClose={() => {
            setCreating(false)
            setEditing(null)
          }}
          onSaved={(rule) => {
            setCreating(false)
            setEditing(null)
            setError(null)
            setNotice(
              editing ? `“${rule.title}” was saved.` : `“${rule.title}” was created.${rule.nextDate ? ` Next due date: ${formatCalendarDate(rule.nextDate)}.` : ''}`,
            )
          }}
        />
      )}
      {ending && (
        <ConfirmDialog
          open
          title={`End “${ending.title}”?`}
          message="No more tasks are created. The tasks it already created stay. This cannot be undone; pause it if you may need it again."
          confirmLabel="End it"
          destructive
          loading={change.isPending}
          onConfirm={() => void act(ending, 'end', 'has ended.')}
          onCancel={() => setEnding(null)}
        />
      )}
    </>
  )
}
