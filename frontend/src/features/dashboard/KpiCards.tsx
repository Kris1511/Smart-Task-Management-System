import type { DashboardKpis } from '../../api/types'
import { StatTiles, type StatTile } from '../../components/ui/StatTiles'
import { formatPercent } from '../../utils/format'

export function KpiCards({ kpis }: { kpis: DashboardKpis }) {
  const tiles: StatTile[] = [
    {
      label: 'Active projects',
      value: kpis.activeProjects.toLocaleString(),
      hint: 'Status Active, not archived',
    },
    {
      label: 'Utilization rate',
      value: kpis.utilizationRate === null ? 'Unavailable' : formatPercent(kpis.utilizationRate),
      available: kpis.utilizationRate !== null,
      hint: 'Team members with open tasks',
    },
    {
      label: 'Average completion time',
      value: kpis.averageCompletionDays === null ? 'Unavailable' : kpis.averageCompletionDays.toFixed(1),
      unit: kpis.averageCompletionDays === null ? undefined : kpis.averageCompletionDays === 1 ? 'day' : 'days',
      available: kpis.averageCompletionDays !== null,
      hint: 'Tasks finished in the last 30 days',
    },
    {
      label: 'At-risk projects',
      value: kpis.atRiskProjects.toLocaleString(),
      alert: kpis.atRiskProjects > 0,
      hint: 'Overdue tasks or past end date',
    },
  ]

  return <StatTiles tiles={tiles} label="Key metrics" />
}
