import { ArrowRightLeft, Users } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import type { TeamMember, TeamQuery } from '../../api/types'
import { Badge, WorkloadBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { FilterSelect, Pagination, SuccessNotice } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { cn } from '../../utils/cn'
import { formatMinutes } from '../../utils/duration'
import { useAuth } from '../auth/AuthContext'
import { useProjects } from '../projects/queries'
import { MoveTasksDialog } from './MoveTasksDialog'
import { useTeam } from './queries'
import { TeamTabs } from './TeamTabs'
import { WorkloadChart } from './WorkloadChart'

const PAGE_SIZE = 20

type Sort = NonNullable<TeamQuery['sort']>
const SORT_OPTIONS: { value: Sort; label: string }[] = [
  { value: 'openTasks,desc', label: 'Most open tasks' },
  { value: 'openTasks,asc', label: 'Fewest open tasks' },
  { value: 'overdueTasks,desc', label: 'Most overdue tasks' },
  { value: 'estimatedMinutes,desc', label: 'Most estimated time' },
  { value: 'completedTasks,desc', label: 'Most completed tasks' },
  { value: 'name,asc', label: 'Name (A–Z)' },
]

/** Who has how much to do, in the projects the reader can see. Managers can move tasks from one person to another. */
export function WorkloadPage() {
  const { hasRole } = useAuth()
  const [projectId, setProjectId] = useState('')
  const [sort, setSort] = useState<Sort>('openTasks,desc')
  const [page, setPage] = useState(0)
  const [moving, setMoving] = useState<TeamMember | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const chosenProject = Number(projectId) || undefined
  const team = useTeam({ projectId: chosenProject, page, size: PAGE_SIZE, sort })
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })
  const manageable = new Set((projects.data?.content ?? []).filter((p) => p.canManage).map((p) => p.id))
  const canMoveFrom = (m: TeamMember) =>
    hasRole('ADMIN', 'PROJECT_MANAGER') && m.openTasks > 0 && m.projects.some((p) => manageable.has(p.id))

  const columns: Column<TeamMember>[] = [
    {
      key: 'name',
      header: 'Name',
      render: (m) => (
        <Link to={`/tasks?assignee=${m.userId}`} className="inline-flex items-center gap-2 font-medium text-brand-600" aria-label={`View tasks for ${m.fullName}`}>
          {m.fullName}
          {!m.active && <Badge className="bg-page text-ink-muted">Inactive</Badge>}
        </Link>
      ),
    },
    { key: 'open', header: 'Pending', align: 'right', numeric: true, render: (m) => m.openTasks },
    {
      key: 'overdue',
      header: 'Overdue',
      align: 'right',
      numeric: true,
      render: (m) => <span className={m.overdueTasks > 0 ? 'font-medium text-critical-ink' : undefined}>{m.overdueTasks}</span>,
    },
    { key: 'completed', header: 'Completed (30 days)', align: 'right', numeric: true, render: (m) => m.completedTasks },
    {
      key: 'estimate',
      header: 'Estimated time',
      align: 'right',
      numeric: true,
      className: 'whitespace-nowrap',
      render: (m) => (
        <>
          {m.estimatedMinutes > 0 ? formatMinutes(m.estimatedMinutes) : '—'}
          {m.tasksWithoutEstimate > 0 && <span className="block text-xs text-ink-muted">{m.tasksWithoutEstimate} without estimate</span>}
        </>
      ),
    },
    { key: 'workload', header: 'Workload', render: (m) => <WorkloadBadge status={m.workload} /> },
    {
      key: 'actions',
      header: <span className="sr-only">Actions</span>,
      align: 'right',
      render: (m) =>
        canMoveFrom(m) ? (
          <Button
            variant="secondary"
            size="sm"
            className="whitespace-nowrap"
            icon={<ArrowRightLeft className="h-3.5 w-3.5" />}
            aria-label={`Move tasks of ${m.fullName}`}
            onClick={() => setMoving(m)}
          >
            Move tasks
          </Button>
        ) : null,
    },
  ]

  const loading = cn('transition-opacity', team.isPlaceholderData && 'opacity-60')

  return (
    <>
      <PageHeader title="Team workload" description="Who has how much to do in the projects you can access." />
      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />
      <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
        <TeamTabs />
        <div role="group" aria-label="Filters" className="flex flex-wrap gap-3">
          <FilterSelect
            label="Project"
            value={projectId}
            onChange={(value) => {
              setProjectId(value)
              setPage(0)
            }}
          >
            <option value="">All projects</option>
            {(projects.data?.content ?? []).map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect
            label="Sort by"
            value={sort}
            onChange={(value) => {
              setSort(value as Sort)
              setPage(0)
            }}
          >
            {SORT_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </FilterSelect>
        </div>
      </div>

      {team.isPending ? (
        <Card>
          <LoadingState label="Loading the workload…" />
        </Card>
      ) : team.isError ? (
        <Card>
          <ErrorState
            title="We couldn't load the workload"
            message={team.error instanceof ApiError ? team.error.message : 'Please try again.'}
            onRetry={() => void team.refetch()}
          />
        </Card>
      ) : team.data.content.length === 0 ? (
        <Card>
          <EmptyState
            icon={<Users className="h-6 w-6" />}
            title="No team members yet"
            description="Once you are part of a project, its members and their work appear here."
          />
        </Card>
      ) : (
        <div className="stagger flex flex-col gap-4" aria-busy={team.isFetching || undefined}>
          <Card aria-labelledby="distribution-title">
            <CardHeader title="Open tasks per person" titleId="distribution-title" />
            <div className={loading}>
              <WorkloadChart rows={team.data.content} />
            </div>
          </Card>
          <Card aria-labelledby="people-title">
            <CardHeader title="Workload in numbers" titleId="people-title" subtitle="Overloaded: 10 or more open tasks, or 3 or more overdue." />
            <div className={loading}>
              <DataTable caption="Workload per person" columns={columns} rows={team.data.content} rowKey={(m) => m.userId} />
              <Pagination
                page={team.data.page}
                size={team.data.size}
                total={team.data.totalElements}
                totalPages={team.data.totalPages}
                onPage={setPage}
              />
            </div>
          </Card>
        </div>
      )}

      {moving && (
        <MoveTasksDialog
          member={moving}
          projectId={chosenProject}
          onClose={() => setMoving(null)}
          onMoved={(message) => {
            setNotice(message)
            setMoving(null)
          }}
        />
      )}
    </>
  )
}
