import { Columns3, List, Plus } from 'lucide-react'
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router'
import { TASK_PRIORITIES, TASK_STATUSES, type Task, type TaskQuery } from '../../api/types'
import { PriorityBadge, StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { FilterSelect, Pagination, SearchInput, SuccessNotice } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useDebouncedValue } from '../../hooks/useDebouncedValue'
import { cn } from '../../utils/cn'
import { PRIORITY_LABELS, STATUS_LABELS, startOfLocalDay } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { useLiveConnected } from '../notifications/liveStatus'
import { useProjects } from '../projects/queries'
import { useTeam } from '../team/queries'
import { useTasks } from './queries'
import { DueDate, TaskFlags, TaskStatusSelect, TaskTitle } from './TaskBits'
import { TaskBoard } from './TaskBoard'
import { TaskFormDialog } from './TaskFormDialog'
import { TaskTabs } from './TaskTabs'

const PAGE_SIZE = 20
/** The board shows one page of this size; it says so when there are more. */
const BOARD_SIZE = 100
/** People working on the same board see each other's changes after at most this long. */
const BOARD_REFRESH_MS = 30_000

type Sort = NonNullable<TaskQuery['sort']>
const SORT_OPTIONS: Array<{ value: Sort; label: string }> = [
  { value: 'dueAt,asc', label: 'Due date' },
  { value: 'priority,desc', label: 'Priority (urgent first)' },
  { value: 'status,asc', label: 'Status' },
  { value: 'updatedAt,desc', label: 'Recently updated' },
  { value: 'createdAt,desc', label: 'Newest first' },
  { value: 'title,asc', label: 'Title (A–Z)' },
]

const DUE_OPTIONS = {
  overdue: 'Overdue',
  today: 'Due today',
  week: 'Due in the next 7 days',
} as const
type DueFilter = keyof typeof DUE_OPTIONS

/** Due-date filter → query parameters, using the user's local days. */
function dueRange(due: DueFilter | null): Pick<TaskQuery, 'dueFrom' | 'dueTo' | 'overdue'> {
  if (due === 'overdue') return { overdue: true }
  if (due === 'today') return { dueFrom: startOfLocalDay(0), dueTo: startOfLocalDay(1) }
  if (due === 'week') return { dueFrom: startOfLocalDay(0), dueTo: startOfLocalDay(7) }
  return {}
}

function oneOf<T extends string>(values: readonly T[], value: string | null): T | null {
  return value !== null && (values as readonly string[]).includes(value) ? (value as T) : null
}

/**
 * FR-05/FR-09: tasks in every project the user can see (`/tasks`), or only theirs (`/tasks/my`).
 * Filters live in the URL, so links such as `/tasks?projectId=3` and the header search work.
 */
export function TasksPage({ mine = false }: { mine?: boolean }) {
  const { state, hasRole } = useAuth()
  const canCreate = hasRole('ADMIN', 'PROJECT_MANAGER')
  const navigate = useNavigate()
  const location = useLocation()
  const [params, setParams] = useSearchParams()
  const [notice, setNotice] = useState<string | null>((location.state as { notice?: string } | null)?.notice ?? null)
  const [creating, setCreating] = useState(false)

  // --- filters from the URL -------------------------------------------------
  const urlQ = params.get('q') ?? ''
  const projectId = Number(params.get('projectId')) || undefined
  const status = oneOf(TASK_STATUSES, params.get('status'))
  const priority = oneOf(TASK_PRIORITIES, params.get('priority'))
  const assignee = mine ? 'me' : (params.get('assignee') ?? '')
  const due = oneOf(Object.keys(DUE_OPTIONS) as DueFilter[], params.get('due'))
  const sort = (SORT_OPTIONS.find((o) => o.value === params.get('sort'))?.value ?? 'dueAt,asc') as Sort
  const page = Math.max(0, Number(params.get('page')) || 0)
  const board = params.get('view') === 'board'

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

  // The search box is local while typing; the debounced value goes to the URL. A new `q` from the
  // header search replaces what is in the box.
  const [search, setSearch] = useState(urlQ)
  const [lastUrlQ, setLastUrlQ] = useState(urlQ)
  if (urlQ !== lastUrlQ) {
    setLastUrlQ(urlQ)
    setSearch(urlQ)
  }
  const debounced = useDebouncedValue(search.trim(), 300)
  // Runs only when the settled text changes, so a new `q` from the header is never overwritten by
  // the box's previous value. `setParams` changes with every URL change, hence the ref.
  const setParamsRef = useRef(setParams)
  useEffect(() => {
    setParamsRef.current = setParams
  })
  useEffect(() => {
    setParamsRef.current(
      (prev) => {
        if ((prev.get('q') ?? '').trim() === debounced) return prev
        const next = new URLSearchParams(prev)
        if (debounced) next.set('q', debounced)
        else next.delete('q')
        next.delete('page')
        return next
      },
      { replace: true },
    )
  }, [debounced])

  const dueParams = useMemo(() => dueRange(due), [due])
  const query: TaskQuery = {
    q: urlQ.trim() || undefined,
    projectId,
    status: board ? undefined : (status ?? undefined),
    priority: priority ?? undefined,
    assignee: assignee || undefined,
    ...dueParams,
    page: board ? 0 : page,
    size: board ? BOARD_SIZE : PAGE_SIZE,
    sort,
  }
  const live = useLiveConnected()
  const tasks = useTasks(query, { refreshMs: board && !live ? BOARD_REFRESH_MS : undefined })
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })
  const team = useTeam({ page: 0, size: 100, sort: 'name,asc', projectId }, !mine)
  const people = (team.data?.content ?? []).filter((p) => p.userId !== state.user?.id)

  const filtersActive = Boolean(urlQ || projectId || (!board && status) || priority || (!mine && assignee) || due)
  const title = mine ? 'My tasks' : 'Tasks'

  return (
    <>
      <PageHeader
        title={title}
        description={mine ? 'Tasks assigned to you.' : hasRole('ADMIN') ? 'Tasks in every active project.' : 'Tasks in the projects you belong to.'}
        actions={
          canCreate && (
            <Button icon={<Plus className="h-4 w-4" />} onClick={() => setCreating(true)}>
              New task
            </Button>
          )
        }
      />
      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <TaskTabs />
        <div role="group" aria-label="View" className="flex gap-1 rounded-full bg-surface p-1 shadow-card">
          <ViewButton active={!board} onClick={() => update({ view: null }, false)} icon={<List className="h-4 w-4" />}>
            List
          </ViewButton>
          <ViewButton active={board} onClick={() => update({ view: 'board' }, false)} icon={<Columns3 className="h-4 w-4" />}>
            Board
          </ViewButton>
        </div>
      </div>

      <Card aria-label={title}>
        <div className="mb-4 flex flex-wrap items-end gap-3">
          <SearchInput label="Search tasks" value={search} onChange={setSearch} placeholder="Search by task title" />
          <FilterSelect label="Project" value={projectId ? String(projectId) : ''} onChange={(v) => update({ projectId: v || null })}>
            <option value="">All projects</option>
            {projects.data?.content.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
                {p.archived ? ' (archived)' : ''}
              </option>
            ))}
            {/* A project from a link that is not in the first page of projects still shows as selected. */}
            {projectId && projects.data && !projects.data.content.some((p) => p.id === projectId) && (
              <option value={projectId}>Project #{projectId}</option>
            )}
          </FilterSelect>
          {!board && (
            <FilterSelect label="Status" value={status ?? ''} onChange={(v) => update({ status: v || null })}>
              <option value="">All statuses</option>
              {TASK_STATUSES.map((s) => (
                <option key={s} value={s}>
                  {STATUS_LABELS[s]}
                </option>
              ))}
            </FilterSelect>
          )}
          <FilterSelect label="Priority" value={priority ?? ''} onChange={(v) => update({ priority: v || null })}>
            <option value="">All priorities</option>
            {TASK_PRIORITIES.map((p) => (
              <option key={p} value={p}>
                {PRIORITY_LABELS[p]}
              </option>
            ))}
          </FilterSelect>
          {!mine && (
            <FilterSelect label="Assignee" value={assignee} onChange={(v) => update({ assignee: v || null })}>
              <option value="">Anyone</option>
              <option value="me">Me</option>
              <option value="unassigned">Unassigned</option>
              {people.map((p) => (
                <option key={p.userId} value={p.userId}>
                  {p.fullName}
                  {p.active ? '' : ' (inactive)'}
                </option>
              ))}
              {/* A person from a link who is not in the list (yet) still shows as selected. */}
              {/^\d+$/.test(assignee) && !people.some((p) => String(p.userId) === assignee) && (
                <option value={assignee}>{Number(assignee) === state.user?.id ? state.user.fullName : `Person #${assignee}`}</option>
              )}
            </FilterSelect>
          )}
          <FilterSelect label="Due" value={due ?? ''} onChange={(v) => update({ due: v || null })}>
            <option value="">Any time</option>
            {Object.entries(DUE_OPTIONS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect label="Sort" value={sort} onChange={(v) => update({ sort: v === 'dueAt,asc' ? null : v })}>
            {SORT_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </FilterSelect>
        </div>

        {tasks.isPending ? (
          <LoadingState label="Loading tasks…" />
        ) : tasks.isError ? (
          <ErrorState title="Could not load tasks" message={tasks.error.message} onRetry={() => void tasks.refetch()} />
        ) : tasks.data.content.length === 0 ? (
          <EmptyState
            title={filtersActive ? 'No tasks match these filters' : mine ? 'Nothing assigned to you' : 'No tasks yet'}
            description={
              filtersActive
                ? 'Try a different search or fewer filters.'
                : mine
                  ? 'Tasks a project manager assigns to you appear here.'
                  : canCreate
                    ? 'Create a task in one of your projects to get started.'
                    : 'Tasks appear here once you are a member of a project that has some.'
            }
            action={
              !filtersActive && canCreate && !mine ? (
                <Button size="sm" onClick={() => setCreating(true)}>
                  New task
                </Button>
              ) : undefined
            }
          />
        ) : (
          <div aria-busy={tasks.isFetching || undefined} className={tasks.isPlaceholderData ? 'opacity-60 transition-opacity' : undefined}>
            {board ? (
              <TaskBoard tasks={tasks.data.content} total={tasks.data.totalElements} />
            ) : (
              <>
                <DataTable caption={title} columns={columns} rows={tasks.data.content} rowKey={(t) => t.id} />
                <Pagination
                  page={tasks.data.page}
                  size={tasks.data.size}
                  total={tasks.data.totalElements}
                  totalPages={tasks.data.totalPages}
                  onPage={(p) => update({ page: p > 0 ? String(p) : null }, false)}
                />
              </>
            )}
          </div>
        )}
      </Card>

      {creating && (
        <TaskFormDialog
          key="new"
          projectId={projectId}
          onClose={() => setCreating(false)}
          onSaved={(task) => {
            setCreating(false)
            navigate(`/tasks/${task.id}`, { state: { notice: `Task "${task.title}" was created.` } })
          }}
        />
      )}
    </>
  )
}

function ViewButton({ active, onClick, icon, children }: { active: boolean; onClick: () => void; icon: ReactNode; children: string }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'inline-flex items-center gap-1.5 rounded-full px-4 py-1.5 text-sm font-medium transition-colors duration-200',
        active ? 'bg-brand-500 text-on-brand' : 'text-ink-muted hover:bg-canvas hover:text-ink',
      )}
    >
      <span aria-hidden="true">{icon}</span>
      {children}
    </button>
  )
}

const columns: Column<Task>[] = [
  {
    key: 'title',
    header: 'Task',
    render: (t) => (
      <div className="max-w-md">
        <TaskTitle task={t} />
        {(t.openDependencies > 0 || t.recurringTaskId) && (
          <div className="mt-1 flex items-center gap-2">
            <TaskFlags task={t} />
          </div>
        )}
      </div>
    ),
  },
  {
    key: 'assignee',
    header: 'Assignee',
    className: 'hidden md:table-cell',
    render: (t) => (t.assignee ? <span className="whitespace-nowrap">{t.assignee.fullName}</span> : <span className="text-ink-subtle">Unassigned</span>),
  },
  { key: 'status', header: 'Status', render: (t) => (t.canChangeStatus ? <TaskStatusSelect task={t} /> : <StatusBadge status={t.status} />) },
  { key: 'priority', header: 'Priority', render: (t) => <PriorityBadge priority={t.priority} /> },
  { key: 'due', header: 'Due', className: 'whitespace-nowrap', render: (t) => <DueDate task={t} /> },
]
