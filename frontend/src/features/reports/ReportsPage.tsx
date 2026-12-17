import { UpcomingFeature } from '../../components/UpcomingFeature'

export function ReportsPage() {
  return (
    <UpcomingFeature
      title="Reports"
      description="Project and task summaries for a date range."
      phase={7}
      planned={['Date-range filters', 'Downloadable project and task summaries (CSV)', 'Scoped to the data you can access']}
    />
  )
}
