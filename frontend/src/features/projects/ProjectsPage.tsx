import { Archive, FolderPlus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { PROJECT_STATUSES, type Project, type ProjectProgress, type ProjectQuery, type ProjectStatus } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { FilterSelect, Pagination, SearchInput } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useDebouncedValue } from '../../hooks/useDebouncedValue'
import { formatDateRange, PROJECT_ROLE_LABELS, PROJECT_STATUS_LABELS } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { useProjectProgress } from '../tasks/queries'
import { ProgressBar } from './ProgressBar'
import { ProjectFormDialog } from './ProjectFormDialog'
import { ProjectStatusBadge } from './ProjectStatusBadge'
import { useProjects } from './queries'

const PAGE_SIZE = 20

const SORT_OPTIONS: Array<{ value: NonNullable<ProjectQuery['sort']>; label: string }> = [
  { value: 'updatedAt,desc', label: 'Recently updated' },
  { value: 'name,asc', label: 'Name (A–Z)' },
  { value: 'endDate,asc', label: 'End date' },
  { value: 'createdAt,desc', label: 'Newest first' },
]

function buildColumns(progress: Map<number, ProjectProgress> | undefined): Column<Project>[] {
  return [
  {
    key: 'name',
    header: 'Project',
    render: (project) => (
      <div className="min-w-0 max-w-md">
        <Link to={`/projects/${project.id}`} className="font-medium text-ink hover:text-brand-600 hover:underline">
          {project.name}
        </Link>
        {project.description && <p className="truncate text-xs text-ink-muted">{project.description}</p>}
      </div>
    ),
  },
  {
    key: 'owner',
    header: 'Owner',
    className: 'hidden md:table-cell',
    render: (project) => <span className="whitespace-nowrap">{project.owner.fullName}</span>,
  },
  { key: 'members', header: 'Members', align: 'right', numeric: true, render: (project) => project.memberCount },
  {
    key: 'progress',
    header: 'Progress',
    className: 'hidden sm:table-cell',
    render: (project) => {
      const p = progress?.get(project.id)
      if (!progress) return <span className="text-ink-subtle">…</span>
      if (!p) return <span className="text-ink-subtle">—</span>
      return <ProgressBar done={p.done} total={p.total} compact />
    },
  },
  {
    key: 'status',
    header: 'Status',
    render: (project) =>
      project.archived ? (
        <Badge>
          <Archive className="h-3.5 w-3.5 text-ink-muted" aria-hidden="true" />
          Archived
        </Badge>
      ) : (
        <ProjectStatusBadge status={project.status} />
      ),
  },
  {
    key: 'dates',
    header: 'Dates',
    className: 'hidden lg:table-cell whitespace-nowrap',
    render: (project) => formatDateRange(project.startDate, project.endDate) ?? <span className="text-ink-subtle">—</span>,
  },
  {
    key: 'myRole',
    header: 'My role',
    className: 'hidden xl:table-cell',
    render: (project) => (project.myRole ? PROJECT_ROLE_LABELS[project.myRole] : <span className="text-ink-subtle">Admin</span>),
  },
  ]
}

/** FR-03: projects the user owns or belongs to (every project for admins). */
export function ProjectsPage() {
  const { hasRole } = useAuth()
  const canCreate = hasRole('ADMIN', 'PROJECT_MANAGER')
  const navigate = useNavigate()

  const [search, setSearch] = useState('')
  const [status, setStatus] = useState<ProjectStatus | ''>('')
  const [archived, setArchived] = useState(false)
  const [sort, setSort] = useState<NonNullable<ProjectQuery['sort']>>('updatedAt,desc')
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const q = useDebouncedValue(search.trim(), 300)

  const projects = useProjects({
    q: q || undefined,
    status: status || undefined,
    archived: archived || undefined,
    page,
    size: PAGE_SIZE,
    sort,
  })

  const ids = projects.data?.content.map((p) => p.id) ?? []
  const progress = useProjectProgress(ids)
  const progressById = progress.data ? new Map(progress.data.map((p) => [p.projectId, p])) : undefined
  // On a progress error the column shows "—"; the list itself stays usable.
  const columns = buildColumns(progress.isError ? new Map() : progressById)

  const filter = <T,>(setter: (value: T) => void) => (value: T) => {
    setter(value)
    setPage(0)
  }
  const filtersActive = Boolean(q || status)

  return (
    <>
      <PageHeader
        title="Projects"
        description={hasRole('ADMIN') ? 'Every project in the organization.' : 'Projects you own or belong to.'}
        actions={
          canCreate && (
            <Button icon={<FolderPlus className="h-4 w-4" />} onClick={() => setCreating(true)}>
              New project
            </Button>
          )
        }
      />

      <Card aria-label="Projects">
        <div className="mb-4 flex flex-wrap items-end gap-3">
          <SearchInput label="Search projects" value={search} onChange={filter(setSearch)} placeholder="Search by project name" />
          <FilterSelect label="Status" value={status} onChange={(v) => filter(setStatus)(v as ProjectStatus | '')}>
            <option value="">All statuses</option>
            {PROJECT_STATUSES.map((s) => (
              <option key={s} value={s}>
                {PROJECT_STATUS_LABELS[s]}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect label="Show" value={archived ? 'archived' : 'current'} onChange={(v) => filter(setArchived)(v === 'archived')}>
            <option value="current">Current projects</option>
            <option value="archived">Archived projects</option>
          </FilterSelect>
          <FilterSelect label="Sort" value={sort} onChange={(v) => setSort(v as typeof sort)}>
            {SORT_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </FilterSelect>
        </div>

        {projects.isPending ? (
          <LoadingState label="Loading projects…" />
        ) : projects.isError ? (
          <ErrorState title="Could not load projects" message={projects.error.message} onRetry={() => void projects.refetch()} />
        ) : (
          <div aria-busy={projects.isFetching || undefined} className={projects.isPlaceholderData ? 'opacity-60 transition-opacity' : undefined}>
            <DataTable
              caption={archived ? 'Archived projects' : 'Projects'}
              columns={columns}
              rows={projects.data.content}
              rowKey={(project) => project.id}
              empty={
                <EmptyState
                  title={filtersActive ? 'No projects match these filters' : archived ? 'No archived projects' : 'No projects yet'}
                  description={
                    filtersActive
                      ? 'Try a different search or status.'
                      : archived
                        ? 'Projects you archive appear here and can be restored.'
                        : canCreate
                          ? 'Create a project to start organising work.'
                          : 'You will see projects here once a project manager adds you.'
                  }
                  action={
                    !filtersActive && !archived && canCreate ? (
                      <Button size="sm" onClick={() => setCreating(true)}>
                        New project
                      </Button>
                    ) : undefined
                  }
                />
              }
            />
            <Pagination
              page={projects.data.page}
              size={projects.data.size}
              total={projects.data.totalElements}
              totalPages={projects.data.totalPages}
              onPage={setPage}
            />
          </div>
        )}
      </Card>

      {creating && (
        <ProjectFormDialog
          key="new"
          onClose={() => setCreating(false)}
          onSaved={(project) => {
            setCreating(false)
            navigate(`/projects/${project.id}`, { state: { notice: `Project "${project.name}" was created.` } })
          }}
        />
      )}
    </>
  )
}
