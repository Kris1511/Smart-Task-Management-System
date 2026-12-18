import { Link } from 'react-router'
import type { ProjectReportRow } from '../../api/types'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { ProgressBar } from '../projects/ProgressBar'
import { ProjectStatusBadge } from '../projects/ProjectStatusBadge'

const columns: Column<ProjectReportRow>[] = [
  {
    key: 'name',
    header: 'Project',
    render: (row) => (
      <Link to={`/projects/${row.id}`} className="font-medium text-ink hover:text-brand-600 hover:underline">
        {row.name}
      </Link>
    ),
  },
  { key: 'status', header: 'Status', render: (row) => <ProjectStatusBadge status={row.status} /> },
  { key: 'progress', header: 'Progress', render: (row) => <ProgressBar done={row.done} total={row.total} compact /> },
  { key: 'open', header: 'Open', align: 'right', numeric: true, render: (row) => row.open },
  {
    key: 'overdue',
    header: 'Overdue',
    align: 'right',
    numeric: true,
    render: (row) => <span className={row.overdue > 0 ? 'font-medium text-critical-ink' : undefined}>{row.overdue}</span>,
  },
  { key: 'created', header: 'Created in period', align: 'right', numeric: true, render: (row) => row.createdInPeriod },
  { key: 'completed', header: 'Completed in period', align: 'right', numeric: true, render: (row) => row.completedInPeriod },
]

/** Progress of each project: task counts right now, plus what was created and completed in the period. */
export function ProjectProgressTable({ rows, caption }: { rows: ProjectReportRow[]; caption: string }) {
  return (
    <DataTable
      caption={caption}
      columns={columns}
      rows={rows}
      rowKey={(r) => r.id}
      empty={<p className="py-6 text-center text-sm text-ink-muted">No projects match these filters.</p>}
    />
  )
}
