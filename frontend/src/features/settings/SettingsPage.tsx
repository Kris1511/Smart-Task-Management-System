import { UpcomingFeature } from '../../components/UpcomingFeature'

export function SettingsPage() {
  return (
    <UpcomingFeature
      title="Settings"
      description="Preferences for your account."
      phase={7}
      planned={['Notification preferences', 'Display preferences', 'Organization settings (Admins only)']}
    />
  )
}
