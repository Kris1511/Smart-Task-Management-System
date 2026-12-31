import { AlertTriangle, CheckCircle2, CircleSlash, RefreshCw } from 'lucide-react'
import type { ReactNode } from 'react'
import type { JobStatus, ServiceCheck, ServiceStatus } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { StatTiles, type StatTile } from '../../components/ui/StatTiles'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime, formatRelativeTime } from '../../utils/format'
import { useSystemStatus } from './queries'

const SERVICE_LABELS: Record<string, string> = {
  'auth-service': 'Accounts and sign-in',
  'project-service': 'Projects',
  'task-service': 'Tasks and figures',
  'notification-service': 'Notifications and audit log',
}

const JOB_LABELS: Record<string, string> = {
  'outgoing-events': 'Passing on events',
  'recurring-tasks': 'Creating recurring tasks',
  'due-soon': 'Reminders before the due date',
  overdue: 'Notices about overdue tasks',
  emails: 'Sending emails',
  'account-cleanup': 'Deleting expired sessions and old sign-ins',
}

/** How the services are doing right now. Administrators only, on the route and in the API. */
export function SystemPage() {
  const status = useSystemStatus()
  return (
    <>
      <PageHeader
        title="System status"
        description="How the services behind TaskFlow are doing. Updated every 30 seconds."
        actions={
          <Button
            variant="secondary"
            icon={<RefreshCw className="h-4 w-4" />}
            disabled={status.isFetching}
            onClick={() => void status.refetch()}
          >
            Check now
          </Button>
        }
      />
      {status.isPending ? (
        <LoadingState label="Asking the services…" />
      ) : status.isError && !status.data ? (
        <ErrorState title="Could not check the services" message={status.error.message} onRetry={() => void status.refetch()} />
      ) : (
        <>
          <StatTiles label="Overview" tiles={overview(status.data)} />
          <div className="mt-4 grid grid-cols-1 gap-4 lg:grid-cols-2">
            {status.data.services.map((service) => (
              <ServiceCard key={service.service} service={service} />
            ))}
          </div>
          <p className="mt-4 text-xs text-ink-muted" role="status">
            {status.isError ? 'The last check failed. ' : ''}Checked {formatDateTime(status.data.checkedAt)}
          </p>
        </>
      )}
    </>
  )
}

function overview({ services, email, liveConnections }: NonNullable<ReturnType<typeof useSystemStatus>['data']>): StatTile[] {
  const running = services.filter((s) => s.available).length
  const queues = services.flatMap((s) => (s.outgoingEvents ? [s.outgoingEvents] : []))
  const failed = queues.reduce((sum, q) => sum + q.failed, 0)
  return [
    { label: 'Services running', value: `${running} of ${services.length}`, alert: running < services.length, hint: 'Services that answered' },
    {
      label: 'Events on their way',
      value: String(queues.reduce((sum, q) => sum + q.waiting, 0)),
      alert: failed > 0,
      hint: failed > 0 ? `${failed} given up after 3 days` : 'Waiting to become notifications and log entries',
    },
    email.configured
      ? {
          label: 'Notifications to email', // several can share one email
          value: String(email.waiting),
          alert: email.failedToday + email.accountFailedToday > 0,
          hint: `Last 24 hours: ${email.sentToday} sent, ${email.failedToday} failed. Codes and links: ${email.accountSentToday} sent, ${email.accountFailedToday} failed`,
        }
      : { label: 'Emails', value: 'Off', available: false, hint: 'No mail server is set up' },
    { label: 'Live connections', value: String(liveConnections), hint: 'Open browser windows that get news at once' },
  ]
}

function ServiceCard({ service }: { service: ServiceStatus }) {
  const id = `service-${service.service}`
  const healthy = service.available && service.database?.up && service.redis?.up && !service.jobs?.some((job) => job.failingSince)
  return (
    <Card aria-labelledby={id}>
      <CardHeader
        titleId={id}
        title={SERVICE_LABELS[service.service] ?? service.service}
        subtitle={service.service}
        actions={
          <Badge>
            {healthy ? <State icon="good">Running</State> : service.available ? <State icon="warning">Needs attention</State> : <State icon="off">Not reachable</State>}
          </Badge>
        }
      />
      {service.available ? (
        <dl className="grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)] gap-x-4 gap-y-2 text-sm sm:grid-cols-[auto_minmax(0,1fr)] sm:gap-x-6">
          <Row label="Running since">{service.startedAt && formatDateTime(service.startedAt)}</Row>
          <Row label="Database">
            <Check check={service.database} down="Not reachable" />
          </Row>
          <Row label="Redis">
            <Check check={service.redis} down="Not reachable; everything works, but more slowly" />
          </Row>
          {service.memory && (
            <Row label="Memory">
              {service.memory.usedMb} of {service.memory.maxMb} MB
            </Row>
          )}
          {service.outgoingEvents && (
            <Row label="Events on their way">
              {service.outgoingEvents.waiting}
              {service.outgoingEvents.oldestSince && `, the oldest from ${formatRelativeTime(service.outgoingEvents.oldestSince)}`}
              {service.outgoingEvents.failed > 0 && `, ${service.outgoingEvents.failed} given up`}
            </Row>
          )}
          {service.jobs?.map((job) => (
            <Row key={job.name} label={JOB_LABELS[job.name] ?? job.name}>
              <Job job={job} />
            </Row>
          ))}
        </dl>
      ) : (
        <p className="text-sm text-ink-muted">The service did not answer. What depends on it does not work at the moment.</p>
      )}
    </Card>
  )
}

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-ink-muted">{label}</dt>
      <dd className="text-ink">{children}</dd>
    </>
  )
}

function Check({ check, down }: { check: ServiceCheck | null; down: string }) {
  if (check?.up) return <State icon="good">Answers in {check.millis} ms</State>
  return <State icon="warning">{down}</State>
}

function Job({ job }: { job: JobStatus }) {
  if (job.failingSince) return <State icon="warning">Failing since {formatDateTime(job.failingSince)}</State>
  return (
    <State icon="good">
      Last run {formatRelativeTime(job.lastRunAt)} ({job.lastHandled} handled)
    </State>
  )
}

const ICONS = {
  good: <CheckCircle2 className="text-good" aria-hidden="true" />,
  warning: <AlertTriangle className="text-serious" aria-hidden="true" />,
  off: <CircleSlash className="text-critical" aria-hidden="true" />,
}

/** An icon and what it means. The icon stays beside the first line when the text needs several. */
function State({ icon, children }: { icon: keyof typeof ICONS; children: ReactNode }) {
  return (
    <span className="inline-flex items-start gap-1.5 [&>svg]:mt-[0.2em] [&>svg]:h-[1.05em] [&>svg]:w-[1.05em] [&>svg]:shrink-0">
      {ICONS[icon]}
      <span className="min-w-0">{children}</span>
    </span>
  )
}
