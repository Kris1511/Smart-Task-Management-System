import { UserPlus, Users } from 'lucide-react'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import type { Project, TeamMember, TeamQuery } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Badge, WorkloadBadge } from '../../components/ui/Badge'
import { Button, IconButton } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { FilterSelect, Pagination, SearchInput, SuccessNotice } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useDebouncedValue } from '../../hooks/useDebouncedValue'
import { cn } from '../../utils/cn'
import { PROJECT_ROLE_LABELS, ROLE_LABELS } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { useProjects } from '../projects/queries'
import { AddToProjectDialog } from './AddToProjectDialog'
import { useTeam } from './queries'
import { TeamTabs } from './TeamTabs'

const PAGE_SIZE = 20
/** Project chips shown per person before "+N more". */
const MAX_CHIPS = 3

const SORT_OPTIONS: { value: NonNullable<TeamQuery['sort']>; label: string }[] = [
  { value: 'name,asc', label: 'Name (A–Z)' },
  { value: 'openTasks,desc', label: 'Most open tasks' },
  { value: 'workload,desc', label: 'Highest workload' },
]

/** SRS: name, role, active task count and workload of the people in your projects. */
export function TeamPage() {
  const { hasRole } = useAuth()
  const canManageMembers = hasRole('ADMIN', 'PROJECT_MANAGER')
  const [params] = useSearchParams()

  const [search, setSearch] = useState('')
  const [projectId, setProjectId] = useState(params.get('project') ?? '')
  const [sort, setSort] = useState<NonNullable<TeamQuery['sort']>>(
    () => SORT_OPTIONS.find((o) => o.value === params.get('sort'))?.value ?? 'name,asc',
  )
  const [page, setPage] = useState(0)
  const q = useDebouncedValue(search.trim(), 300)

  const team = useTeam({ q: q || undefined, projectId: Number(projectId) || undefined, page, size: PAGE_SIZE, sort })
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })
  const [adding, setAdding] = useState<TeamMember | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  /** Any filter change goes back to the first page. */
  const filter = <T,>(setter: (value: T) => void) => (value: T) => {
    setter(value)
    setPage(0)
  }
  const filtersActive = Boolean(q || projectId)

  // Projects the caller may add people to; the server decides `canManage` and checks again on add.
  const manageable = (projects.data?.content ?? []).filter((p) => p.canManage && !p.archived)
  const addableFor = (member: TeamMember): Project[] => {
    const current = new Set(member.projects.map((p) => p.id))
    return manageable.filter((p) => !current.has(p.id))
  }

  const columns: Column<TeamMember>[] = [
    {
      key: 'name',
      header: 'Name',
      render: (m) => (
        <div className="flex items-center gap-3">
          <Avatar name={m.fullName} size="sm" />
          <div className="min-w-0">
            <p className="flex items-center gap-2 font-medium text-ink">
              <span className="truncate">{m.fullName}</span>
              {!m.active && <Badge className="bg-page text-ink-muted">Inactive</Badge>}
            </p>
            <p className="truncate text-xs text-ink-muted">
              {m.jobTitle ? `${m.jobTitle} · ` : ''}
              {m.email}
            </p>
          </div>
        </div>
      ),
    },
    { key: 'role', header: 'Role', render: (m) => <span className="whitespace-nowrap text-ink-muted">{ROLE_LABELS[m.role]}</span> },
    {
      key: 'projects',
      header: 'Projects',
      render: (m) => (
        <ul className="flex max-w-xs flex-wrap gap-1" aria-label={`Projects of ${m.fullName}`}>
          {m.projects.slice(0, MAX_CHIPS).map((p) => (
            <li key={p.id}>
              <Link
                to={`/projects/${p.id}`}
                title={`${p.name} (${PROJECT_ROLE_LABELS[p.projectRole]})`}
                className="inline-block max-w-40 truncate rounded-full border border-line px-2 py-0.5 text-xs text-ink hover:border-brand-200 hover:bg-brand-50"
              >
                {p.name}
                {p.projectRole !== 'MEMBER' && <span className="text-ink-muted"> · {PROJECT_ROLE_LABELS[p.projectRole]}</span>}
              </Link>
            </li>
          ))}
          {m.projects.length > MAX_CHIPS && (
            <li className="px-1 py-0.5 text-xs text-ink-muted" title={m.projects.slice(MAX_CHIPS).map((p) => p.name).join(', ')}>
              +{m.projects.length - MAX_CHIPS} more
              <span className="sr-only">: {m.projects.slice(MAX_CHIPS).map((p) => p.name).join(', ')}</span>
            </li>
          )}
        </ul>
      ),
    },
    { key: 'open', header: 'Open tasks', align: 'right', numeric: true, render: (m) => m.openTasks },
    {
      key: 'overdue',
      header: 'Overdue',
      align: 'right',
      numeric: true,
      render: (m) => <span className={m.overdueTasks > 0 ? 'font-medium text-critical-ink' : undefined}>{m.overdueTasks}</span>,
    },
    { key: 'workload', header: 'Workload', render: (m) => <WorkloadBadge status={m.workload} /> },
    {
      key: 'actions',
      header: <span className="sr-only">Actions</span>,
      align: 'right',
      render: (m) => (
        <div className="flex items-center justify-end gap-3 whitespace-nowrap">
          <Link to={`/tasks?assignee=${m.userId}`} className="text-sm font-medium text-brand-600 hover:underline" aria-label={`View tasks for ${m.fullName}`}>
            View tasks
          </Link>
          {canManageMembers && m.active && addableFor(m).length > 0 && (
            // Icon-only keeps the row narrow; the name (and tooltip) says what it does.
            <IconButton label={`Add ${m.fullName} to a project`} className="border border-line" onClick={() => setAdding(m)}>
              <UserPlus className="h-4 w-4" aria-hidden="true" />
            </IconButton>
          )}
        </div>
      ),
    },
  ]

  return (
    <div>
      <PageHeader title="Team members" description="People in the projects you can access, with their current workload." />
      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />
      <div className="mb-4 flex">
        <TeamTabs />
      </div>

      <Card>
        <div role="group" aria-label="Filters" className="mb-4 flex flex-wrap items-end gap-3">
          <SearchInput label="Search team members" value={search} onChange={filter(setSearch)} placeholder="Search by name, email or job title" />
          <FilterSelect label="Project" value={projectId} onChange={filter(setProjectId)}>
            <option value="">All projects</option>
            {(projects.data?.content ?? []).map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect label="Sort by" value={sort} onChange={filter((v: string) => setSort(v as NonNullable<TeamQuery['sort']>))}>
            {SORT_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </FilterSelect>
        </div>

        {team.isPending ? (
          <LoadingState label="Loading team members…" />
        ) : team.isError ? (
          <ErrorState
            title="We couldn't load team members"
            message={team.error instanceof ApiError ? team.error.message : 'Please try again.'}
            onRetry={() => team.refetch()}
          />
        ) : team.data.totalElements === 0 ? (
          <EmptyState
            icon={<Users className="h-6 w-6" />}
            title={filtersActive ? 'No one matches these filters' : 'No team members yet'}
            description={
              filtersActive
                ? 'Try another search or project.'
                : 'Team members are the people in your projects. Once you are part of a project, its members appear here.'
            }
            action={
              filtersActive && (
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => {
                    setSearch('')
                    setProjectId('')
                    setPage(0)
                  }}
                >
                  Clear filters
                </Button>
              )
            }
          />
        ) : (
          <div className={cn('transition-opacity', team.isPlaceholderData && 'opacity-60')} aria-busy={team.isFetching || undefined}>
            <DataTable caption="Team members" columns={columns} rows={team.data.content} rowKey={(m) => m.userId} />
            <Pagination page={team.data.page} size={team.data.size} total={team.data.totalElements} totalPages={team.data.totalPages} onPage={setPage} />
          </div>
        )}
      </Card>

      {adding && (
        <AddToProjectDialog
          member={adding}
          projects={addableFor(adding)}
          onClose={() => setAdding(null)}
          onAdded={(project) => {
            setNotice(`${adding.fullName} was added to ${project.name}.`)
            setAdding(null)
          }}
        />
      )}
    </div>
  )
}
