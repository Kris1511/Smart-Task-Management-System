import { Link } from 'react-router'
import type { WorkloadRow } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Badge, WorkloadBadge } from '../../components/ui/Badge'
import { DataTable, type Column } from '../../components/ui/DataTable'

const columns: Column<WorkloadRow>[] = [
  {
    key: 'name',
    header: 'Name',
    render: (row) => (
      <div className="flex items-center gap-3">
        <Avatar name={row.fullName} size="sm" />
        <div className="min-w-0">
          <p className="flex items-center gap-2 font-medium text-ink">
            <span className="truncate">{row.fullName}</span>
            {!row.active && <Badge className="bg-page text-ink-muted">Inactive</Badge>}
          </p>
          {row.jobTitle && <p className="truncate text-xs text-ink-muted">{row.jobTitle}</p>}
        </div>
      </div>
    ),
  },
  { key: 'active', header: 'Active tasks', align: 'right', numeric: true, render: (row) => row.activeTasks },
  { key: 'overdue', header: 'Overdue', align: 'right', numeric: true, render: (row) => row.overdueTasks },
  { key: 'status', header: 'Status', render: (row) => <WorkloadBadge status={row.status} /> },
  {
    key: 'action',
    header: <span className="sr-only">Actions</span>,
    align: 'right',
    render: (row) => (
      <Link
        to={`/tasks?assignee=${row.userId}`}
        className="text-sm font-medium whitespace-nowrap text-brand-600 hover:underline"
        aria-label={`View tasks for ${row.fullName}`}
      >
        View tasks
      </Link>
    ),
  },
]

export function WorkloadTable({ rows }: { rows: WorkloadRow[] }) {
  return (
    <DataTable
      caption="Team workload"
      columns={columns}
      rows={rows}
      rowKey={(r) => r.userId}
      empty={<p className="py-6 text-center text-sm text-ink-muted">No team members in your projects yet.</p>}
    />
  )
}
