import { BarChart3 } from 'lucide-react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import type { AnalyticsSummary } from '../../api/types'
import { Card, CardHeader } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { cn } from '../../utils/cn'
import { formatCalendarDate, formatDateTime } from '../../utils/format'
import { PriorityChart } from '../dashboard/PriorityChart'
import { StatusDistribution } from '../dashboard/StatusDistribution'
import { WorkloadTable } from '../dashboard/WorkloadTable'
import { PerformanceTiles } from './PerformanceTiles'
import { PeriodFilters } from './PeriodFilters'
import { PeriodTotals } from './PeriodTotals'
import { ProjectProgressTable } from './ProjectProgressTable'
import { TrendChart } from './TrendChart'
import { useAnalytics } from './queries'
import { usePeriodFilters } from './usePeriodFilters'

export function AnalyticsPage() {
  const filters = usePeriodFilters()
  const analytics = useAnalytics(filters.query)

  return (
    <div>
      <PageHeader
        title="Analytics"
        description="Trends across the projects you can access."
        actions={analytics.data && <p className="text-xs text-ink-muted">Updated {formatDateTime(analytics.data.generatedAt)}</p>}
      />

      <Card className="mb-4">
        <PeriodFilters filters={filters} />
      </Card>

      {filters.query === null ? null : analytics.isPending ? (
        <Card>
          <LoadingState label="Loading analytics…" />
        </Card>
      ) : analytics.isError ? (
        <Card>
          <ErrorState
            title="We couldn't load analytics"
            message={analytics.error instanceof ApiError ? analytics.error.message : 'Please try again.'}
            onRetry={() => analytics.refetch()}
          />
        </Card>
      ) : (
        <AnalyticsContent data={analytics.data} dimmed={analytics.isPlaceholderData} busy={analytics.isFetching} />
      )}
    </div>
  )
}

function AnalyticsContent({ data, dimmed, busy }: { data: AnalyticsSummary; dimmed: boolean; busy: boolean }) {
  if (data.projects.length === 0) {
    return (
      <Card>
        <EmptyState
          icon={<BarChart3 className="h-6 w-6" />}
          title="Nothing to analyse yet"
          description="Analytics cover the active projects you can access. Once you are part of one, its figures appear here."
        />
      </Card>
    )
  }

  return (
    // While new filters load, the previous figures stay on screen, dimmed.
    <div className={cn('stagger grid grid-cols-1 gap-4 transition-opacity xl:grid-cols-12', dimmed && 'opacity-60')} aria-busy={busy || undefined}>
      <Card tone="dark" className="xl:col-span-12" aria-label="Period totals">
        <PeriodTotals totals={data.totals} label="Period totals" />
      </Card>

      <Card className="xl:col-span-12" aria-labelledby="trend-title">
        <CardHeader
          titleId="trend-title"
          title="Created vs completed"
          subtitle={`${data.granularity === 'DAY' ? 'Per day' : 'Per week'}, ${formatCalendarDate(data.from)} – ${formatCalendarDate(data.to)}`}
        />
        <TrendChart data={data} />
      </Card>

      <Card className="xl:col-span-12" aria-labelledby="performance-title">
        <CardHeader titleId="performance-title" title="Performance" subtitle="How the tasks completed in the period went" />
        <PerformanceTiles performance={data.performance} completed={data.totals.completed} />
      </Card>

      <Card className="xl:col-span-8" aria-labelledby="status-title">
        <CardHeader titleId="status-title" title="Task status" subtitle="All tasks, right now" />
        <StatusDistribution distribution={data.statusDistribution} overdueTasks={data.totals.overdue} />
      </Card>

      <Card className="xl:col-span-4" aria-labelledby="priority-title">
        <CardHeader titleId="priority-title" title="Task priority" subtitle="Open tasks, right now" />
        <PriorityChart distribution={data.priorityDistribution} />
      </Card>

      <Card className="xl:col-span-12" aria-labelledby="projects-title">
        <CardHeader titleId="projects-title" title="Project progress" subtitle="Done tasks out of all tasks, per project" />
        <ProjectProgressTable rows={data.projects} caption="Project progress" />
      </Card>

      <Card className="xl:col-span-12" aria-labelledby="workload-title">
        <CardHeader
          titleId="workload-title"
          title="Workload"
          subtitle="The 10 busiest people, right now"
          actions={
            <Link to="/team?sort=workload,desc" className="text-sm font-medium text-brand-600 hover:underline">
              See everyone
            </Link>
          }
        />
        <WorkloadTable rows={data.workload} />
      </Card>
    </div>
  )
}
