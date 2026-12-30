import { Compass, ShieldAlert, Unplug } from 'lucide-react'
import { Link, useRouteError } from 'react-router'
import { Button } from '../components/ui/Button'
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

/** A page is loaded in parts. After an update of TaskFlow the parts of the old version are gone. */
const isMissingPart = (error: unknown) =>
  error instanceof Error && /dynamically imported module|importing a module script|preload CSS/i.test(error.message)

/**
 * Shown instead of a page that failed, so that nobody sees technical text; the browser's console has the details.
 * `standalone`: without the menu around it.
 */
export function RouteErrorPage({ standalone = false }: { standalone?: boolean }) {
  const missingPart = isMissingPart(useRouteError())
  const card = (
    <Card role="alert">
      <EmptyState
        icon={<Unplug className="h-6 w-6" />}
        title={missingPart ? 'This page could not be loaded' : 'Something went wrong on this page'}
        description={
          missingPart
            ? 'TaskFlow may have been updated, or the connection was interrupted. Reload the page to continue.'
            : 'Your saved data is safe. Reload the page; if this happens again, tell your administrator what you were doing.'
        }
        action={
          <div className="flex flex-wrap items-center justify-center gap-4">
            <Button onClick={() => window.location.reload()}>Reload page</Button>
            {homeLink}
          </div>
        }
      />
    </Card>
  )
  return standalone ? <main className="mx-auto flex min-h-full max-w-xl flex-col justify-center p-4">{card}</main> : card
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
