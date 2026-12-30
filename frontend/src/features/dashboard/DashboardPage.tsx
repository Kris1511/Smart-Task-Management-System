import { useQuery } from '@tanstack/react-query'
import { FolderPlus, RefreshCw } from 'lucide-react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { browserTimeZone, fetchDashboardSummary } from '../../api/dashboard'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { KpiCards } from './KpiCards'
import { PriorityChart } from './PriorityChart'
import { StatusDistribution } from './StatusDistribution'
import { TeamActivityHeatmap } from './TeamActivityHeatmap'
import { WorkloadTable } from './WorkloadTable'
import { dashboardQueryKey } from './queries'

export function DashboardPage() {
  const { hasRole } = useAuth()
  const timeZone = browserTimeZone()
  const query = useQuery({
    queryKey: dashboardQueryKey(timeZone),
    queryFn: () => fetchDashboardSummary(timeZone),
    staleTime: 30_000,
  })

  if (query.isPending) {
    return (
      <Card>
        <LoadingState label="Loading dashboard…" />
      </Card>
    )
  }

  if (query.isError) {
    const error = query.error
    return (
      <Card>
        <ErrorState
          title="We couldn't load the dashboard"
          message={error instanceof ApiError ? error.message : 'Please try again.'}
          onRetry={() => query.refetch()}
        />
      </Card>
    )
  }

  const data = query.data
  const totalTasks = data.statusDistribution.reduce((s, d) => s + d.count, 0)

  if (data.kpis.activeProjects === 0 && totalTasks === 0) {
    const canCreate = hasRole('ADMIN', 'PROJECT_MANAGER')
    return (
      <Card>
        <EmptyState
          icon={<FolderPlus className="h-6 w-6" />}
          title="No projects yet"
          description={
            canCreate
              ? 'Create your first project and add tasks to see progress here.'
              : "You're not a member of any project yet. Your project manager will add you."
          }
          action={
            canCreate && (
              <Link to="/projects" className="text-sm font-medium text-brand-600 hover:underline">
                Go to projects
              </Link>
            )
          }
        />
      </Card>
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="sr-only">Dashboard</h1>
        <p className="text-xs text-ink-muted">Updated {formatDateTime(data.generatedAt)}</p>
        <Button
          variant="secondary"
          size="sm"
          icon={<RefreshCw className={query.isFetching ? 'h-3.5 w-3.5 animate-spin' : 'h-3.5 w-3.5'} aria-hidden="true" />}
          onClick={() => query.refetch()}
          disabled={query.isFetching}
        >
          Refresh
        </Button>
      </div>

      <div className="stagger grid grid-cols-1 gap-4 xl:grid-cols-12">
        <Card tone="dark" className="xl:col-span-8" aria-label="Key metrics">
          <KpiCards kpis={data.kpis} />
        </Card>

        <Card className="xl:col-span-4 xl:row-span-2" aria-labelledby="priority-title">
          <CardHeader titleId="priority-title" title="Task priority" subtitle="Open tasks by priority level" />
          <PriorityChart distribution={data.priorityDistribution} />
        </Card>

        <Card className="xl:col-span-8" aria-labelledby="status-title">
          <CardHeader titleId="status-title" title="Task status distribution" subtitle={`${totalTasks} tasks across your projects`} />
          <StatusDistribution distribution={data.statusDistribution} overdueTasks={data.overdueTasks} />
        </Card>

        <Card className="xl:col-span-5" aria-labelledby="activity-title">
          <CardHeader titleId="activity-title" title="Team activity" subtitle="Task updates by day and hour" />
          <TeamActivityHeatmap activity={data.teamActivity} />
        </Card>

        <Card className="xl:col-span-7" aria-labelledby="workload-title">
          <CardHeader
            titleId="workload-title"
            title="Team workload"
            actions={
              <Link to="/team" className="text-sm font-medium text-brand-600 hover:underline">
                See all
              </Link>
            }
          />
          <WorkloadTable rows={data.teamWorkload} />
        </Card>
      </div>
    </div>
  )
}
