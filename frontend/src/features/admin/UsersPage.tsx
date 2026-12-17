import { UpcomingFeature } from '../../components/UpcomingFeature'

export function UsersPage() {
  return (
    <UpcomingFeature
      title="User management"
      description="Create, activate and deactivate accounts."
      phase={3}
      planned={['List users with role and status', 'Create users and assign roles', 'Activate and deactivate accounts']}
    />
  )
}
