import { UpcomingFeature } from '../../components/UpcomingFeature'

export function TeamPage() {
  return (
    <UpcomingFeature
      title="Team members"
      description="People in your projects and their workload."
      phase={7}
      planned={['Name, role and active task count', 'Workload indicators', 'Membership management for Admins and Project Managers']}
    />
  )
}
