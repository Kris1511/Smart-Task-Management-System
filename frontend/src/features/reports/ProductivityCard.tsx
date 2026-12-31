import { Users } from 'lucide-react'
import { ApiError } from '../../api/client'
import type { PeriodQuery, PersonProductivity, ProductivityReport } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { Card, CardHeader } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { cn } from '../../utils/cn'
import { formatDuration } from '../../utils/duration'
import { formatPercent } from '../../utils/format'
import { useProductivityReport } from '../analytics/queries'

const NONE = <span className="text-ink-subtle">–</span>

const columns: Column<PersonProductivity>[] = [
  {
    key: 'name',
    header: 'Person',
    render: (p) => (
      <div>
        <p className="flex flex-wrap items-center gap-2 font-medium text-ink">
          {p.fullName}
          {!p.active && <Badge className="bg-page text-ink-muted">Inactive</Badge>}
        </p>
        {p.jobTitle && <p className="text-xs text-ink-muted">{p.jobTitle}</p>}
      </div>
    ),
  },
  { key: 'completed', header: 'Completed', align: 'right', numeric: true, render: (p) => p.completed },
  {
    key: 'onTime',
    header: 'On time',
    align: 'right',
    numeric: true,
    className: 'whitespace-nowrap',
    render: (p) => (p.onTimeRate === null ? NONE : `${formatPercent(p.onTimeRate)} (${p.onTime} of ${p.onTime + p.late})`),
  },
  {
    key: 'days',
    header: 'Average days',
    align: 'right',
    numeric: true,
    render: (p) => (p.averageCompletionDays === null ? NONE : p.averageCompletionDays.toFixed(1)),
  },
  { key: 'open', header: 'Open now', align: 'right', numeric: true, render: (p) => p.openTasks },
  {
    key: 'overdue',
    header: 'Overdue now',
    align: 'right',
    numeric: true,
    render: (p) => <span className={p.overdueTasks > 0 ? 'font-medium text-critical-ink' : undefined}>{p.overdueTasks}</span>,
  },
  {
    key: 'time',
    header: 'Recorded time',
    align: 'right',
    numeric: true,
    className: 'whitespace-nowrap',
    render: (p) => (p.trackedSeconds === 0 ? NONE : formatDuration(p.trackedSeconds)),
  },
]

/** "12 tasks completed, 80% of those with a due date on time, after 2.5 days on average". */
function describeTotals({ completed, completedUnassigned, onTimeRate, averageCompletionDays }: ProductivityReport['totals']): string {
  const parts = [`${completed} ${completed === 1 ? 'task' : 'tasks'} completed`]
  if (completedUnassigned > 0) parts.push(`${completedUnassigned} without an assignee`)
  if (averageCompletionDays !== null) parts.push(`${averageCompletionDays.toFixed(1)} days on average`)
  if (onTimeRate !== null) parts.push(`${formatPercent(onTimeRate)} on time`)
  return parts.join(' · ')
}

/** What people completed in the projects the person manages. A task counts for whoever it is assigned to. */
export function ProductivityCard({ query }: { query: PeriodQuery }) {
  const report = useProductivityReport(query)
  return (
    <Card aria-labelledby="productivity-title" className="mt-4">
      <CardHeader
        titleId="productivity-title"
        title="Employee productivity"
        subtitle={
          report.data && report.data.totals.completed > 0
            ? describeTotals(report.data.totals)
            : 'What people completed in the period, in the projects you manage'
        }
      />
      {report.isPending ? (
        <LoadingState label="Loading productivity…" />
      ) : report.isError ? (
        <ErrorState
          title="We couldn't load the productivity report"
          message={report.error instanceof ApiError ? report.error.message : 'Please try again.'}
          onRetry={() => void report.refetch()}
        />
      ) : report.data.people.length === 0 ? (
        <EmptyState icon={<Users className="h-6 w-6" />} title="Nobody to report on" description="This covers the members of the projects you manage." />
      ) : (
        <div className={cn('transition-opacity', report.isPlaceholderData && 'opacity-60')} aria-busy={report.isFetching || undefined}>
          <DataTable caption="Employee productivity" columns={columns} rows={report.data.people} rowKey={(p) => p.userId} />
        </div>
      )}
    </Card>
  )
}
