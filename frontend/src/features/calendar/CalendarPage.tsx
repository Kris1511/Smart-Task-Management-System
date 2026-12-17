import { UpcomingFeature } from '../../components/UpcomingFeature'

export function CalendarPage() {
  return (
    <UpcomingFeature
      title="Calendar"
      description="Task deadlines in your local timezone."
      phase={7}
      planned={['Day, week and month views', 'Open a task from its calendar entry']}
    />
  )
}
