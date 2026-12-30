import { Clock } from 'lucide-react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import type { PeriodQuery, TimeReport, TimeReportTask } from '../../api/types'
import { Card, CardHeader } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { cn } from '../../utils/cn'
import { formatDuration, formatMinutes } from '../../utils/duration'
import { useTimeReport } from './queries'

const projectColumns: Column<TimeReport['projects'][number]>[] = [
  {
    key: 'name',
    header: 'Project',
    render: (p) => (
      <Link to={`/projects/${p.id}`} className="font-medium text-ink hover:text-brand-600 hover:underline">
        {p.name}
      </Link>
    ),
  },
  { key: 'people', header: 'People', align: 'right', numeric: true, render: (p) => p.people },
  { key: 'time', header: 'Time', align: 'right', numeric: true, render: (p) => formatDuration(p.trackedSeconds) },
]

const peopleColumns: Column<TimeReport['people'][number]>[] = [
  { key: 'name', header: 'Person', render: (p) => p.fullName },
  { key: 'tasks', header: 'Tasks', align: 'right', numeric: true, render: (p) => p.tasks },
  { key: 'time', header: 'Time', align: 'right', numeric: true, render: (p) => formatDuration(p.trackedSeconds) },
]

const taskColumns: Column<TimeReportTask>[] = [
  {
    key: 'title',
    header: 'Task',
    render: (t) => (
      <div className="max-w-md min-w-0">
        <Link to={`/tasks/${t.id}`} className="font-medium break-words text-ink hover:text-brand-600 hover:underline">
          {t.title}
        </Link>
        <p className="truncate text-xs text-ink-muted">{t.projectName}</p>
      </div>
    ),
  },
  { key: 'time', header: 'In period', align: 'right', numeric: true, render: (t) => formatDuration(t.trackedSeconds) },
  { key: 'total', header: 'In total', align: 'right', numeric: true, render: (t) => formatDuration(t.totalSeconds) },
  {
    key: 'estimate',
    header: 'Estimate',
    align: 'right',
    numeric: true,
    render: (t) => (t.estimatedMinutes ? formatMinutes(t.estimatedMinutes) : <span className="text-ink-subtle">None</span>),
  },
  { key: 'difference', header: 'Against estimate', align: 'right', numeric: true, render: (t) => <Difference task={t} /> },
]

/** Total time against the estimate, in words, so that it does not rely on colour. */
function Difference({ task }: { task: TimeReportTask }) {
  if (!task.estimatedMinutes) return <span className="text-ink-subtle">–</span>
  const over = task.totalSeconds - task.estimatedMinutes * 60
  if (over > 0) return <span className="font-medium whitespace-nowrap text-critical-ink">{formatDuration(over)} over</span>
  return <span className="whitespace-nowrap">{over === 0 ? 'Exact' : `${formatDuration(-over)} left`}</span>
}

/** Recorded time in the projects the person manages: by project, by person and by task. */
export function TimeReportCard({ query }: { query: PeriodQuery }) {
  const report = useTimeReport(query)
  return (
    <Card aria-labelledby="time-report-title" className="mt-4">
      <CardHeader
        titleId="time-report-title"
        title="Recorded time"
        subtitle={
          report.data && report.data.trackedSeconds > 0
            ? `${formatDuration(report.data.trackedSeconds)} in the period, in the projects you manage`
            : 'Time that people recorded in the period, in the projects you manage'
        }
      />
      {report.isPending ? (
        <LoadingState label="Loading recorded time…" />
      ) : report.isError ? (
        <ErrorState
          title="We couldn't load the recorded time"
          message={report.error instanceof ApiError ? report.error.message : 'Please try again.'}
          onRetry={() => void report.refetch()}
        />
      ) : report.data.projects.length === 0 ? (
        <EmptyState icon={<Clock className="h-6 w-6" />} title="No time recorded in this period" description="People record time on the page of a task." />
      ) : (
        <div className={cn('flex flex-col gap-8 transition-opacity', report.isPlaceholderData && 'opacity-60')} aria-busy={report.isFetching || undefined}>
          <div className="grid grid-cols-1 gap-8 xl:grid-cols-2">
            <DataTable narrow caption="Time by project" columns={projectColumns} rows={report.data.projects} rowKey={(p) => p.id} />
            <DataTable narrow caption="Time by person" columns={peopleColumns} rows={report.data.people} rowKey={(p) => p.userId} />
          </div>
          <DataTable caption="Time by task" columns={taskColumns} rows={report.data.tasks} rowKey={(t) => t.id} />
        </div>
      )}
    </Card>
  )
}
