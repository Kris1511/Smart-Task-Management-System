import { Avatar } from '../../components/ui/Avatar'
import { Card } from '../../components/ui/Card'
import { UpcomingFeature } from '../../components/UpcomingFeature'
import { ROLE_LABELS } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'

export function ProfilePage() {
  const { state } = useAuth()
  const user = state.user

  return (
    <UpcomingFeature
      title="My profile"
      description="Your account details."
      phase={7}
      planned={['Edit your name and job title', 'Change your password']}
    >
      {user && (
        <Card className="mb-4">
          <div className="flex items-center gap-4">
            <Avatar name={user.fullName} className="h-14 w-14 text-lg" />
            <dl className="grid gap-1 text-sm">
              <div>
                <dt className="sr-only">Name</dt>
                <dd className="text-base font-semibold text-ink">{user.fullName}</dd>
              </div>
              <div>
                <dt className="sr-only">Email</dt>
                <dd className="text-ink-muted">{user.email}</dd>
              </div>
              <div>
                <dt className="sr-only">Role</dt>
                <dd className="text-ink-muted">{ROLE_LABELS[user.role]}</dd>
              </div>
            </dl>
          </div>
        </Card>
      )}
    </UpcomingFeature>
  )
}
