import { UpcomingFeature } from '../../components/UpcomingFeature'

export function AnalyticsPage() {
  return (
    <UpcomingFeature
      title="Analytics"
      description="Trends across the projects you can access."
      phase={7}
      planned={['Task completion trend', 'Overdue counts', 'Priority distribution', 'Workload and project progress']}
    />
  )
}
