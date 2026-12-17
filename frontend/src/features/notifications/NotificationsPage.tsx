import { UpcomingFeature } from '../../components/UpcomingFeature'

export function NotificationsPage() {
  return (
    <UpcomingFeature
      title="Notifications"
      description="Assignments, due dates and task updates."
      phase={6}
      planned={['Unread and read notifications with timestamps', 'Mark one or all as read', 'Links to the related task or project']}
    />
  )
}
