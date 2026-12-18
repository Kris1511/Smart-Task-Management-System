import { AlertTriangle, Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { TASK_STATUSES, type Project } from '../../api/types'
import { PriorityBadge, StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { STATUS_LABELS } from '../../utils/format'
import { useProjectProgress, useTasks } from '../tasks/queries'
import { DueDate } from '../tasks/TaskBits'
import { TaskFormDialog } from '../tasks/TaskFormDialog'
import { ProgressBar } from './ProgressBar'

const PREVIEW = 5

/** Progress and the next few tasks of one project, with a link to the full, filterable list. */
export function ProjectTasksCard({ project }: { project: Project }) {
  const navigate = useNavigate()
  const [creating, setCreating] = useState(false)
  const progress = useProjectProgress([project.id])
  const tasks = useTasks({ projectId: project.id, page: 0, size: PREVIEW, sort: 'dueAt,asc' })
  const summary = progress.data?.[0]
  const canCreate = project.canManage && !project.archived

  return (
    <Card aria-labelledby="tasks-title" className="mt-6">
      <CardHeader
        title="Tasks"
        titleId="tasks-title"
        actions={
          <div className="flex flex-wrap gap-2">
            <Link to={`/tasks?projectId=${project.id}`} className="inline-flex h-8 items-center rounded-lg px-3 text-sm font-medium text-brand-600 hover:bg-brand-50">
              View all tasks
            </Link>
            {canCreate && (
              <Button size="sm" icon={<Plus className="h-4 w-4" />} onClick={() => setCreating(true)}>
                New task
              </Button>
            )}
          </div>
        }
      />

      {progress.isPending || tasks.isPending ? (
        <LoadingState label="Loading tasks…" />
      ) : progress.isError || tasks.isError ? (
        <ErrorState
          title="Could not load tasks"
          message={(progress.error ?? tasks.error)?.message ?? "Please try again."}
          onRetry={() => void Promise.all([progress.refetch(), tasks.refetch()])}
        />
      ) : !summary || summary.total === 0 ? (
        <EmptyState
          title="No tasks yet"
          description={canCreate ? 'Break the work down into tasks and assign them to members.' : 'Tasks added to this project appear here.'}
        />
      ) : (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
          <div>
            <ProgressBar done={summary.done} total={summary.total} />
            <ul className="mt-4 flex flex-col gap-2 text-sm">
              {TASK_STATUSES.map((s) => (
                <li key={s} className="flex items-center justify-between gap-3">
                  <span className="text-ink-muted">{STATUS_LABELS[s]}</span>
                  <span className="font-medium text-ink tabular-nums">{summary.byStatus[s]}</span>
                </li>
              ))}
            </ul>
            {summary.overdue > 0 && (
              <Link
                to={`/tasks?projectId=${project.id}&due=overdue`}
                className="mt-4 inline-flex items-center gap-1.5 text-sm font-medium text-critical-ink hover:underline"
              >
                <AlertTriangle className="h-4 w-4" aria-hidden="true" />
                {summary.overdue} overdue {summary.overdue === 1 ? 'task' : 'tasks'}
              </Link>
            )}
          </div>
          <div className="min-w-0">
            <h3 className="mb-2 text-sm font-medium text-ink-muted">Next due</h3>
            <ul className="divide-y divide-line">
              {tasks.data.content.map((t) => (
                <li key={t.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 py-2.5">
                  <div className="min-w-0">
                    <Link to={`/tasks/${t.id}`} className="font-medium break-words text-ink hover:text-brand-600 hover:underline">
                      {t.title}
                    </Link>
                    <p className="text-xs text-ink-muted">{t.assignee?.fullName ?? 'Unassigned'}</p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2 text-xs">
                    <StatusBadge status={t.status} />
                    <PriorityBadge priority={t.priority} />
                    <DueDate task={t} />
                  </div>
                </li>
              ))}
            </ul>
          </div>
        </div>
      )}

      {creating && (
        <TaskFormDialog
          key="new"
          projectId={project.id}
          onClose={() => setCreating(false)}
          onSaved={(task) => {
            setCreating(false)
            navigate(`/tasks/${task.id}`, { state: { notice: `Task "${task.title}" was created.` } })
          }}
        />
      )}
    </Card>
  )
}
