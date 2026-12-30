import { Download, FileText } from 'lucide-react'
import { useState } from 'react'
import { ApiError } from '../../api/client'
import { downloadReport } from '../../api/reports'
import type { PeriodQuery, ProjectReport, ReportDownload } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { cn } from '../../utils/cn'
import { formatCalendarDate, formatDateTime } from '../../utils/format'
import { saveFile } from '../../utils/saveFile'
import { PeriodFilters } from '../analytics/PeriodFilters'
import { PeriodTotals } from '../analytics/PeriodTotals'
import { ProjectProgressTable } from '../analytics/ProjectProgressTable'
import { useProjectReport } from '../analytics/queries'
import { usePeriodFilters } from '../analytics/usePeriodFilters'
import { TimeReportCard } from '../time/TimeReportCard'

const DOWNLOADS: { kind: ReportDownload; label: string; description: string }[] = [
  {
    kind: 'projects',
    label: 'Project summary',
    description: 'One row per project: status, dates, task counts, progress, and tasks created and completed in the period.',
  },
  {
    kind: 'tasks',
    label: 'Task list',
    description: 'Every task open at some point in the period, with assignee, reporter, dates and whether it is overdue now.',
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
        description="Project and task summaries for a period, covering the projects you can access."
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

      {filters.query && <TimeReportCard query={filters.query} />}
    </div>
  )
}

function DownloadCard({ query }: { query: PeriodQuery }) {
  const [pending, setPending] = useState<ReportDownload | null>(null)
  const [error, setError] = useState<string | null>(null)

  const download = async (kind: ReportDownload) => {
    setPending(kind)
    setError(null)
    try {
      const file = await downloadReport(kind, query)
      saveFile(file.blob, file.filename)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'The download failed. Please try again.')
    } finally {
      setPending(null)
    }
  }

  return (
    <Card className="mb-4" aria-labelledby="downloads-title">
      <CardHeader
        titleId="downloads-title"
        title="Download"
        subtitle={`CSV files for ${formatCalendarDate(query.from)} – ${formatCalendarDate(query.to)}, with the filters above`}
      />
      {error && (
        <div role="alert" className="mb-3 rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
          {error}
        </div>
      )}
      <ul className="grid gap-3 md:grid-cols-2">
        {DOWNLOADS.map((d) => (
          <li key={d.kind} className="flex flex-col items-start gap-3 rounded-xl border border-line p-4">
            <div>
              <p className="font-medium text-ink">{d.label}</p>
              <p className="mt-1 text-sm text-ink-muted">{d.description}</p>
            </div>
            <Button
              variant="secondary"
              size="sm"
              icon={<Download className="h-3.5 w-3.5" aria-hidden="true" />}
              loading={pending === d.kind}
              disabled={pending !== null}
              onClick={() => download(d.kind)}
            >
              Download {d.label.toLowerCase()} (CSV)
            </Button>
          </li>
        ))}
      </ul>
    </Card>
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
