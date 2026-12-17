import { useParams, useSearchParams } from 'react-router'
import { UpcomingFeature } from '../../components/UpcomingFeature'

export function TasksPage() {
  const [params] = useSearchParams()
  const q = params.get('q')
  return (
    <UpcomingFeature
      title="Tasks"
      description={q ? `Search results for “${q}” will appear here.` : 'Every task you can access, as a list or a board.'}
      phase={5}
      planned={[
        'Table and board views with title, project, assignee, status, priority and due date',
        'Search, filters (status, priority, project, due date), sorting and pagination',
        'Create, edit and assign tasks (Project Managers and Admins)',
      ]}
    />
  )
}

export function MyTasksPage() {
  return (
    <UpcomingFeature
      title="My tasks"
      description="Tasks assigned to you."
      phase={5}
      planned={['Your assigned tasks grouped by status', 'Quick status updates: To do → In progress → In review → Done']}
    />
  )
}

export function TaskDetailPage() {
  const { taskId } = useParams()
  return (
    <UpcomingFeature
      title={`Task #${taskId}`}
      description="Task details, comments and history."
      phase={5}
      planned={['Full task details with status and priority', 'Comments', 'Status change history']}
    />
  )
}
