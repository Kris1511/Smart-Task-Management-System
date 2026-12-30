import { Archive, ArrowLeft, Pencil, RotateCcw, Trash2, UserPlus } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import type { Project, ProjectMember, ProjectRole } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Badge } from '../../components/ui/Badge'
import { Button, IconButton } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { SuccessNotice } from '../../components/ui/ListControls'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { formatDate, formatDateRange, formatDateTime, PROJECT_ROLE_LABELS, ROLE_LABELS } from '../../utils/format'
import { FilesCard } from '../files/FilesCard'
import { AddMemberDialog } from './AddMemberDialog'
import { ProjectFormDialog } from './ProjectFormDialog'
import { ProjectStatusBadge } from './ProjectStatusBadge'
import { ProjectTasksCard } from './ProjectTasksCard'
import {
  useArchiveProject,
  useChangeMemberRole,
  useProject,
  useProjectMembers,
  useRemoveMember,
  useRestoreProject,
} from './queries'

/** FR-03/FR-04: project overview and membership. What you can change is decided by the server (`canManage`). */
export function ProjectDetailPage() {
  const { projectId } = useParams()
  const id = Number(projectId)
  const location = useLocation()
  const [notice, setNotice] = useState<string | null>((location.state as { notice?: string } | null)?.notice ?? null)

  const project = useProject(id)

  if (!Number.isInteger(id) || id <= 0) return <ProjectNotFound />
  if (project.isPending) return <LoadingState label="Loading project…" />
  if (project.isError) {
    if (project.error instanceof ApiError && project.error.status === 404) return <ProjectNotFound />
    return <ErrorState title="Could not load the project" message={project.error.message} onRetry={() => void project.refetch()} />
  }

  return (
    <>
      <BackLink />
      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />
      <ProjectHeader project={project.data} onNotice={setNotice} />
      {/* grid-cols-1 = minmax(0, 1fr): lets the members table scroll inside its card on phones */}
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
        <div className="flex min-w-0 flex-col gap-6">
          <ProjectOverview project={project.data} />
          <FilesCard owner={{ kind: 'projects', id: project.data.id }} canAdd={!project.data.archived} />
        </div>
        <MembersCard project={project.data} onNotice={setNotice} />
      </div>
      <ProjectTasksCard project={project.data} />
    </>
  )
}

function BackLink() {
  return (
    <Link to="/projects" className="mb-4 inline-flex items-center gap-1.5 text-sm font-medium text-ink-muted hover:text-ink">
      <ArrowLeft className="h-4 w-4" aria-hidden="true" />
      All projects
    </Link>
  )
}

/** Shown both for missing projects and for projects the user may not see — the server does not distinguish. */
function ProjectNotFound() {
  return (
    <>
      <BackLink />
      <EmptyState
        title="Project not found"
        description="It may have been removed, or you are not a member of it. Ask the project's manager to add you."
      />
    </>
  )
}

function ProjectHeader({ project, onNotice }: { project: Project; onNotice: (message: string) => void }) {
  const [editing, setEditing] = useState(false)
  const [confirmArchive, setConfirmArchive] = useState(false)
  const archive = useArchiveProject()
  const restore = useRestoreProject()
  const [error, setError] = useState<string | null>(null)

  const doArchive = async () => {
    try {
      await archive.mutateAsync(project.id)
      setConfirmArchive(false)
      onNotice(`"${project.name}" was archived.`)
    } catch (e) {
      setConfirmArchive(false)
      setError(e instanceof ApiError ? e.message : 'Could not archive the project.')
    }
  }

  const doRestore = async () => {
    try {
      await restore.mutateAsync(project.id)
      onNotice(`"${project.name}" was restored.`)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not restore the project.')
    }
  }

  return (
    <div className="mb-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="text-2xl font-semibold tracking-tight break-words text-ink">{project.name}</h1>
            <ProjectStatusBadge status={project.status} />
          </div>
          <p className="mt-1 text-sm text-ink-muted">
            Owned by {project.owner.fullName}
            {project.myRole && ` · You are ${project.myRole === 'OWNER' ? 'the owner' : `a ${PROJECT_ROLE_LABELS[project.myRole].toLowerCase()}`}`}
          </p>
        </div>
        {project.canManage && !project.archived && (
          <div className="flex flex-wrap gap-2">
            <Button variant="secondary" icon={<Pencil className="h-4 w-4" />} onClick={() => setEditing(true)}>
              Edit
            </Button>
            <Button variant="secondary" icon={<Archive className="h-4 w-4" />} onClick={() => setConfirmArchive(true)}>
              Archive
            </Button>
          </div>
        )}
      </div>

      {error && (
        <div role="alert" className="mt-4 rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
          {error}
        </div>
      )}

      {project.archived && (
        <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-lg border border-warning/50 bg-warning/10 px-3 py-2 text-sm text-ink">
          <span className="flex items-center gap-2">
            <Archive className="h-4 w-4 shrink-0 text-serious" aria-hidden="true" />
            This project was archived{project.archivedAt && ` on ${formatDate(project.archivedAt)}`}. It is read-only.
          </span>
          {project.canManage && (
            <Button size="sm" variant="secondary" icon={<RotateCcw className="h-4 w-4" />} loading={restore.isPending} onClick={() => void doRestore()}>
              Restore
            </Button>
          )}
        </div>
      )}

      {editing && (
        <ProjectFormDialog
          key={project.id}
          project={project}
          onClose={() => setEditing(false)}
          onSaved={() => {
            setEditing(false)
            onNotice('Project details were saved.')
          }}
        />
      )}
      <ConfirmDialog
        open={confirmArchive}
        title={`Archive "${project.name}"?`}
        message="Archived projects are hidden from the project list and become read-only. Nothing is deleted, and you can restore the project later."
        confirmLabel="Archive"
        destructive
        loading={archive.isPending}
        onConfirm={() => void doArchive()}
        onCancel={() => setConfirmArchive(false)}
      />
    </div>
  )
}

function ProjectOverview({ project }: { project: Project }) {
  return (
    <Card tone="dark" aria-labelledby="overview-title">
      <CardHeader title="Overview" titleId="overview-title" />
      {project.description ? (
        <p className="text-sm whitespace-pre-line text-ink">{project.description}</p>
      ) : (
        <p className="text-sm text-ink-subtle">No description.</p>
      )}
      <dl className="mt-5 grid grid-cols-[auto_1fr] gap-x-6 gap-y-3 text-sm">
        <Detail label="Dates">{formatDateRange(project.startDate, project.endDate) ?? 'Not scheduled'}</Detail>
        <Detail label="Owner">{project.owner.fullName}</Detail>
        <Detail label="Members">{project.memberCount}</Detail>
        <Detail label="Created">{formatDateTime(project.createdAt)}</Detail>
        <Detail label="Last updated">{formatDateTime(project.updatedAt)}</Detail>
      </dl>
    </Card>
  )
}

function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-ink-muted">{label}</dt>
      <dd className="text-ink">{children}</dd>
    </>
  )
}

function MembersCard({ project, onNotice }: { project: Project; onNotice: (message: string) => void }) {
  const members = useProjectMembers(project.id)
  const changeRole = useChangeMemberRole()
  const remove = useRemoveMember()
  const [adding, setAdding] = useState(false)
  const [removing, setRemoving] = useState<ProjectMember | null>(null)
  const [error, setError] = useState<string | null>(null)
  const editable = project.canManage && !project.archived

  const updateRole = async (member: ProjectMember, role: ProjectRole) => {
    setError(null)
    try {
      await changeRole.mutateAsync({ projectId: project.id, userId: member.userId, role })
      onNotice(`${member.fullName} is now a project ${PROJECT_ROLE_LABELS[role].toLowerCase()}.`)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not change the role.')
    }
  }

  const doRemove = async () => {
    if (!removing) return
    setError(null)
    try {
      await remove.mutateAsync({ projectId: project.id, userId: removing.userId })
      onNotice(`${removing.fullName} was removed from the project.`)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not remove the member.')
    }
    setRemoving(null)
  }

  const columns: Column<ProjectMember>[] = [
    {
      key: 'member',
      header: 'Member',
      render: (m) => (
        <div className="flex items-center gap-3">
          <Avatar name={m.fullName} size="sm" />
          <div className="min-w-0">
            <p className="truncate font-medium text-ink">
              {m.fullName}
              {!m.active && <Badge className="ml-2 align-middle">Inactive</Badge>}
            </p>
            <p className="truncate text-xs text-ink-muted">{m.jobTitle ?? m.email}</p>
          </div>
        </div>
      ),
    },
    {
      key: 'projectRole',
      header: 'Project role',
      render: (m) =>
        editable && m.projectRole !== 'OWNER' ? (
          <select
            aria-label={`Project role for ${m.fullName}`}
            value={m.projectRole}
            disabled={changeRole.isPending}
            onChange={(e) => void updateRole(m, e.target.value as ProjectRole)}
            className="h-8 rounded-full border border-line bg-surface px-2.5 text-sm transition focus:border-brand-500 focus:ring-3 focus:ring-brand-500/15 focus:outline-none"
          >
            <option value="MEMBER">Member</option>
            <option value="MANAGER" disabled={m.role === 'EMPLOYEE'}>
              Manager
            </option>
          </select>
        ) : (
          PROJECT_ROLE_LABELS[m.projectRole]
        ),
    },
    {
      key: 'accountRole',
      header: 'Account role',
      className: 'hidden md:table-cell',
      render: (m) => (m.role ? ROLE_LABELS[m.role] : '—'),
    },
    { key: 'joined', header: 'Joined', className: 'hidden lg:table-cell whitespace-nowrap', render: (m) => formatDate(m.joinedAt) },
    {
      key: 'actions',
      header: <span className="sr-only">Actions</span>,
      align: 'right',
      render: (m) =>
        editable && m.projectRole !== 'OWNER' ? (
          <IconButton label={`Remove ${m.fullName}`} onClick={() => setRemoving(m)}>
            <Trash2 className="h-4 w-4" />
          </IconButton>
        ) : null,
    },
  ]

  return (
    <Card aria-labelledby="members-title">
      <CardHeader
        title="Members"
        titleId="members-title"
        subtitle={editable ? 'Owners and managers can add people, change roles and remove members.' : undefined}
        actions={
          editable && (
            <Button size="sm" icon={<UserPlus className="h-4 w-4" />} onClick={() => setAdding(true)}>
              Add member
            </Button>
          )
        }
      />
      {error && (
        <div role="alert" className="mb-4 rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
          {error}
        </div>
      )}
      {members.isPending ? (
        <LoadingState label="Loading members…" />
      ) : members.isError ? (
        <ErrorState title="Could not load members" message={members.error.message} onRetry={() => void members.refetch()} />
      ) : (
        <DataTable caption="Project members" columns={columns} rows={members.data} rowKey={(m) => m.userId} />
      )}

      {adding && members.data && (
        <AddMemberDialog
          projectId={project.id}
          members={members.data}
          onClose={() => setAdding(false)}
          onAdded={(member) => {
            setAdding(false)
            onNotice(`${member.fullName} was added as a project ${PROJECT_ROLE_LABELS[member.projectRole].toLowerCase()}.`)
          }}
        />
      )}
      <ConfirmDialog
        open={removing !== null}
        title={`Remove ${removing?.fullName ?? ''}?`}
        message="They will lose access to this project, and their unfinished tasks in it become unassigned. You can add them again later."
        confirmLabel="Remove"
        destructive
        loading={remove.isPending}
        onConfirm={() => void doRemove()}
        onCancel={() => setRemoving(null)}
      />
    </Card>
  )
}
