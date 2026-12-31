import { AlertTriangle, CalendarX2 } from 'lucide-react'
import { Link } from 'react-router'
import type { ProjectRisk } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { formatCalendarDate, percentOf } from '../../utils/format'

const columns: Column<ProjectRisk>[] = [
  {
    key: 'name',
    header: 'Project',
    render: (p) => (
      <Link to={`/projects/${p.id}`} className="font-medium break-words text-ink hover:text-brand-600 hover:underline">
        {p.name}
      </Link>
    ),
  },
  { key: 'why', header: 'Why', render: (p) => <Reasons project={p} /> },
  { key: 'blocked', header: 'Blocked', align: 'right', numeric: true, render: (p) => p.blockedTasks },
  { key: 'open', header: 'Open', align: 'right', numeric: true, render: (p) => p.openTasks },
  {
    key: 'progress',
    header: 'Done',
    align: 'right',
    numeric: true,
    render: (p) => (p.progress === null ? <span className="text-ink-subtle">No tasks</span> : `${percentOf(p.progress, 1)}%`),
  },
]

/** In words and with an icon, so that it does not rely on colour. */
function Reasons({ project }: { project: ProjectRisk }) {
  return (
    <div className="flex flex-wrap gap-1.5">
      {project.overdueTasks > 0 && (
        <Badge className="border-critical/30 bg-critical/5">
          <AlertTriangle className="h-3.5 w-3.5 text-critical" aria-hidden="true" />
          {project.overdueTasks} overdue {project.overdueTasks === 1 ? 'task' : 'tasks'}
        </Badge>
      )}
      {project.endDatePassed && project.endDate && (
        <Badge className="border-warning/50 bg-warning/10">
          <CalendarX2 className="h-3.5 w-3.5 text-serious" aria-hidden="true" />
          Should have ended {formatCalendarDate(project.endDate)}
        </Badge>
      )}
    </div>
  )
}

/** The projects behind the "At-risk projects" figure, most overdue tasks first. */
export function ProjectRisks({ risks }: { risks: { total: number; projects: ProjectRisk[] } }) {
  const more = risks.total - risks.projects.length
  return (
    <>
      <DataTable
        caption="Projects at risk"
        columns={columns}
        rows={risks.projects}
        rowKey={(p) => p.id}
        empty={<p className="py-6 text-center text-sm text-ink-muted">No project is at risk: nothing is overdue and no end date has passed.</p>}
      />
      {more > 0 && <p className="mt-2 text-xs text-ink-muted">and {more} more</p>}
    </>
  )
}
