import { Compass, ShieldAlert } from 'lucide-react'
import { Link } from 'react-router'
import { Card } from '../components/ui/Card'
import { EmptyState } from '../components/ui/States'

const homeLink = (
  <Link to="/dashboard" className="text-sm font-medium text-brand-600 hover:underline">
    Back to dashboard
  </Link>
)

export function ForbiddenPage() {
  return (
    <Card>
      <EmptyState
        icon={<ShieldAlert className="h-6 w-6" />}
        title="You don't have access to this page"
        description="Ask an administrator if you think you should have access."
        action={homeLink}
      />
    </Card>
  )
}

export function NotFoundPage() {
  return (
    <Card>
      <EmptyState
        icon={<Compass className="h-6 w-6" />}
        title="Page not found"
        description="The page you're looking for doesn't exist or has moved."
        action={homeLink}
      />
    </Card>
  )
}
