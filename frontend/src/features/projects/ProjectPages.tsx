import { useParams } from 'react-router'
import { UpcomingFeature } from '../../components/UpcomingFeature'

export function ProjectsPage() {
  return (
    <UpcomingFeature
      title="Projects"
      description="Projects you own or belong to."
      phase={4}
      planned={[
        'Project cards with owner, members, status, progress and dates',
        'Create, edit and archive projects (Project Managers and Admins)',
        'Search and pagination',
      ]}
    />
  )
}

export function ProjectDetailPage() {
  const { projectId } = useParams()
  return (
    <UpcomingFeature
      title={`Project #${projectId}`}
      description="Project details, members and task board."
      phase={4}
      planned={['Project overview and progress', 'Member management', 'Task board for this project (Phase 5)']}
    />
  )
}
