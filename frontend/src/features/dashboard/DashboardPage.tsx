import { useQuery, useQueryClient, type UseQueryResult } from '@tanstack/react-query'
import { FolderPlus, RefreshCw } from 'lucide-react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { browserTimeZone, fetchDashboardSummary } from '../../api/dashboard'
import type { DashboardInsights, DueTasks } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime } from '../../utils/format'
import { auditKey } from '../admin/queries'
import { TrendChart } from '../analytics/TrendChart'
import { useAuth } from '../auth/AuthContext'
import { DueTasksCard } from './DueTasksCard'
import { EffortComparison } from './EffortComparison'
import { KpiCards } from './KpiCards'
import { MonthlyCompletion } from './MonthlyCompletion'
import { PriorityChart } from './PriorityChart'
import { ProjectRisks } from './ProjectRisks'
import { RecentAudit } from './RecentAudit'
import { StatusDistribution } from './StatusDistribution'
import { TeamActivityHeatmap } from './TeamActivityHeatmap'
import { WorkloadDistribution } from './WorkloadDistribution'
import { WorkloadTable } from './WorkloadTable'
import { dashboardQueryKey, useDashboardInsights } from './queries'

export function DashboardPage() {
  const { hasRole } = useAuth()
  const queryClient = useQueryClient()
  const timeZone = browserTimeZone()
  const query = useQuery({
    queryKey: dashboardQueryKey(timeZone),
    queryFn: () => fetchDashboardSummary(timeZone),
    staleTime: 30_000,
  })
  const insights = useDashboardInsights(timeZone)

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
  const isAdmin = hasRole('ADMIN')
  const fetching = query.isFetching || insights.isFetching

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
          icon={<RefreshCw className={fetching ? 'h-3.5 w-3.5 animate-spin' : 'h-3.5 w-3.5'} aria-hidden="true" />}
          onClick={() => {
            void query.refetch()
            void insights.refetch()
            if (isAdmin) void queryClient.invalidateQueries({ queryKey: auditKey })
          }}
          disabled={fetching}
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

        <DeadlinesAndTrends insights={insights} />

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

        {insights.data && <WorkloadRisksAndEffort insights={insights.data} effortClassName={isAdmin ? 'xl:col-span-6' : 'xl:col-span-12'} />}

        {isAdmin && <RecentAudit className="xl:col-span-6" />}
      </div>
    </div>
  )
}

/** Loading and failing are shown here once, for all widgets that come from the same request. */
function DeadlinesAndTrends({ insights }: { insights: UseQueryResult<DashboardInsights> }) {
  if (insights.isPending) {
    return (
      <Card className="xl:col-span-12">
        <LoadingState label="Loading deadlines and trends…" />
      </Card>
    )
  }
  if (insights.isError) {
    return (
      <Card className="xl:col-span-12">
        <ErrorState
          title="We couldn't load deadlines and trends"
          message={insights.error instanceof ApiError ? insights.error.message : 'Please try again.'}
          onRetry={() => void insights.refetch()}
        />
      </Card>
    )
  }

  const { myTasks, upcoming, overdue, weeks, months } = insights.data
  const totals = { created: sum(weeks, 'created'), completed: sum(weeks, 'completed') }
  return (
    <>
      <DueTasksCard
        id="my-tasks"
        className="xl:col-span-4"
        title="My tasks for today"
        subtitle={mySubtitle(myTasks)}
        list={myTasks}
        empty="Nothing of yours is due today."
        allTasks="/tasks/my"
        showAssignee={false}
      />
      <DueTasksCard
        id="upcoming"
        className="xl:col-span-4"
        title="Upcoming deadlines"
        subtitle={upcoming.total === 0 ? 'In the next 7 days' : `${tasks(upcoming.total)} in the next 7 days`}
        list={upcoming}
        empty="No task is due in the next 7 days."
        allTasks="/tasks?due=week"
      />
      <DueTasksCard
        id="overdue"
        className="xl:col-span-4"
        title="Overdue tasks"
        subtitle={overdue.total === 0 ? 'Past their due date' : `${tasks(overdue.total)} past the due date`}
        list={overdue}
        empty="Nothing is overdue."
        allTasks="/tasks?due=overdue"
      />

      <Card className="xl:col-span-7" aria-labelledby="weeks-title">
        <CardHeader
          titleId="weeks-title"
          title="Weekly productivity"
          subtitle={`Tasks created and completed in the last ${weeks.length} weeks, this week so far included`}
        />
        <TrendChart data={{ trend: weeks, granularity: 'WEEK', totals, from: weeks[0].start, to: weeks[weeks.length - 1].end }} />
      </Card>
      <Card className="xl:col-span-5" aria-labelledby="months-title">
        <CardHeader
          titleId="months-title"
          title="Monthly completion"
          subtitle={`Tasks completed in the last ${months.length} months, this month so far included`}
        />
        <MonthlyCompletion months={months} />
      </Card>
    </>
  )
}

function WorkloadRisksAndEffort({ insights, effortClassName }: { insights: DashboardInsights; effortClassName: string }) {
  const { workload, risks, effort } = insights
  return (
    <>
      <Card className="xl:col-span-4" aria-labelledby="workload-levels-title">
        <CardHeader titleId="workload-levels-title" title="Workload distribution" subtitle="People by workload, right now" />
        <WorkloadDistribution workload={workload} />
      </Card>
      <Card className="xl:col-span-8" aria-labelledby="risks-title">
        <CardHeader titleId="risks-title" title="Project risks" subtitle="Active projects with overdue tasks or past their end date" />
        <ProjectRisks risks={risks} />
      </Card>
      <Card className={effortClassName} aria-labelledby="effort-title">
        <CardHeader titleId="effort-title" title="Estimated and recorded time" subtitle="Tasks completed in the last 30 days" />
        <EffortComparison effort={effort} />
      </Card>
    </>
  )
}

function sum(points: DashboardInsights['weeks'], key: 'created' | 'completed'): number {
  return points.reduce((total, p) => total + p[key], 0)
}

function tasks(count: number): string {
  return `${count} ${count === 1 ? 'task' : 'tasks'}`
}

function mySubtitle({ total, overdue }: DueTasks): string {
  if (total === 0) return 'Due today or earlier'
  return overdue === 0 ? `${tasks(total)} due today` : `${tasks(total)}, ${overdue} overdue`
}
