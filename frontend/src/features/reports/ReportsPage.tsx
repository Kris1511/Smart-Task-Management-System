import { FileText } from 'lucide-react'
import type { ReactNode } from 'react'
import { downloadAudit } from '../../api/admin'
import { ApiError } from '../../api/client'
import { downloadReport } from '../../api/reports'
import type { AuditFilter, PeriodQuery, ProjectReport, ReportDownload, ReportFormat } from '../../api/types'
import { Card, CardHeader } from '../../components/ui/Card'
import { DownloadButtons, DownloadError } from '../../components/ui/DownloadButtons'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useDownload } from '../../hooks/useDownload'
import { cn } from '../../utils/cn'
import { formatCalendarDate, formatDateTime } from '../../utils/format'
import { PeriodFilters } from '../analytics/PeriodFilters'
import { PeriodTotals } from '../analytics/PeriodTotals'
import { ProjectProgressTable } from '../analytics/ProjectProgressTable'
import { useProjectReport } from '../analytics/queries'
import { usePeriodFilters } from '../analytics/usePeriodFilters'
import { useAuth } from '../auth/AuthContext'
import { addDays, parseISODate } from '../calendar/calendarDates'
import { TimeReportCard } from '../time/TimeReportCard'
import { ProductivityCard } from './ProductivityCard'

const EXCEL_PDF = ['xlsx', 'pdf'] as const
const REPORTS: { kind: ReportDownload; label: string; description: string; formats: readonly ReportFormat[] }[] = [
  {
    kind: 'projects',
    label: 'Project summary',
    description: 'One row per project: status, dates, task counts, progress, and tasks created and completed in the period.',
    formats: [...EXCEL_PDF, 'csv'],
  },
  {
    kind: 'tasks',
    label: 'Task list',
    description: 'Every task open at some point in the period, with assignee, reporter, dates and whether it is overdue now.',
    formats: [...EXCEL_PDF, 'csv'],
  },
  {
    kind: 'productivity',
    label: 'Employee productivity',
    description: 'What each person completed, how much of it on time, and their recorded time, in the projects you manage.',
    formats: EXCEL_PDF,
  },
  {
    kind: 'workload',
    label: 'Workload',
    description: 'Open and overdue tasks and estimated hours per person, right now.',
    formats: EXCEL_PDF,
  },
  {
    kind: 'time',
    label: 'Recorded time',
    description: 'Time by project, person and task, compared with the estimates, in the projects you manage.',
    formats: EXCEL_PDF,
  },
  {
    kind: 'overdue',
    label: 'Overdue tasks',
    description: 'Tasks that are overdue now and were due in the period, the oldest first.',
    formats: EXCEL_PDF,
  },
]

/** SRS: date-range project and task summaries, downloadable, scoped to the caller's projects. ADMIN and PROJECT_MANAGER. */
export function ReportsPage() {
  const filters = usePeriodFilters()
  const report = useProjectReport(filters.query)

  return (
    <div>
      <PageHeader
        title="Reports"
        description="What happened in a period, as figures here and as files to download."
        actions={report.data && <p className="text-xs text-ink-muted">Updated {formatDateTime(report.data.generatedAt)}</p>}
      />

      <Card className="mb-4">
        <PeriodFilters filters={filters} />
      </Card>

      {filters.query && <DownloadCard query={filters.query} />}

      {filters.query === null ? null : report.isPending ? (
        <Card>
          <LoadingState label="Loading report…" />
        </Card>
      ) : report.isError ? (
        <Card>
          <ErrorState
            title="We couldn't load the report"
            message={report.error instanceof ApiError ? report.error.message : 'Please try again.'}
            onRetry={() => report.refetch()}
          />
        </Card>
      ) : (
        <ReportPreview data={report.data} dimmed={report.isPlaceholderData} busy={report.isFetching} />
      )}

      {filters.query && <ProductivityCard query={filters.query} />}
      {filters.query && <TimeReportCard query={filters.query} />}
    </div>
  )
}

function DownloadCard({ query }: { query: PeriodQuery }) {
  const { hasRole } = useAuth()
  const downloads = useDownload()

  return (
    <Card className="mb-4" aria-labelledby="downloads-title">
      <CardHeader
        titleId="downloads-title"
        title="Download"
        subtitle={`Files for ${formatCalendarDate(query.from)} – ${formatCalendarDate(query.to)}, with the filters above`}
      />
      <DownloadError message={downloads.error} />
      <ul className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
        {REPORTS.map((r) => (
          <DownloadItem key={r.kind} label={r.label} description={r.description}>
            <DownloadButtons
              name={r.label}
              formats={r.formats}
              downloads={downloads}
              fetchFile={(format) => downloadReport(r.kind, format, query)}
            />
          </DownloadItem>
        ))}
        {hasRole('ADMIN') && (
          <DownloadItem
            label="Audit history"
            description="Who did what, and when. The Audit log page has more filters. Administrators only."
          >
            <DownloadButtons
              name="Audit history"
              formats={['xlsx', 'pdf'] as const}
              downloads={downloads}
              fetchFile={(format) => downloadAudit(format, auditFilter(query), query.tz)}
            />
          </DownloadItem>
        )}
      </ul>
    </Card>
  )
}

/** The audit log takes instants: the period's days where the person is. */
function auditFilter({ from, to, projectId }: PeriodQuery): AuditFilter {
  return { from: parseISODate(from)!.toISOString(), to: addDays(parseISODate(to)!, 1).toISOString(), projectId }
}

function DownloadItem({ label, description, children }: { label: string; description: string; children: ReactNode }) {
  return (
    <li className="flex flex-col items-start justify-between gap-3 rounded-xl border border-line p-4">
      <div>
        <p className="font-medium text-ink">{label}</p>
        <p className="mt-1 text-sm text-ink-muted">{description}</p>
      </div>
      {children}
    </li>
  )
}

function ReportPreview({ data, dimmed, busy }: { data: ProjectReport; dimmed: boolean; busy: boolean }) {
  if (data.projects.length === 0) {
    return (
      <Card>
        <EmptyState
          icon={<FileText className="h-6 w-6" />}
          title="No projects to report on"
          description="Reports cover the active projects you can access. Create a project or ask to be added to one."
        />
      </Card>
    )
  }
  return (
    <div className={cn('flex flex-col gap-4 transition-opacity', dimmed && 'opacity-60')} aria-busy={busy || undefined}>
      <Card tone="dark" aria-label="Report totals">
        <PeriodTotals totals={data.totals} label="Report totals" />
      </Card>
      <Card aria-labelledby="summary-title">
        <CardHeader titleId="summary-title" title="Project summary" subtitle="The same figures as the project summary download" />
        <ProjectProgressTable rows={data.projects} caption="Project summary" />
      </Card>
    </div>
  )
}
