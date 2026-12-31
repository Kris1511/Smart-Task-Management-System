import { Link } from 'react-router'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime, formatRelativeTime } from '../../utils/format'
import { AuditSubject, AuditWho } from '../admin/AuditBits'
import { ACTION_LABELS, describeChange } from '../admin/auditText'
import { useAudit } from '../admin/queries'

/** The newest entries of the audit log. Only for administrators, here and in the API. */
export function RecentAudit({ className }: { className?: string }) {
  const audit = useAudit({ page: 0, size: 5 })
  return (
    <Card className={className} aria-labelledby="audit-title">
      <CardHeader
        titleId="audit-title"
        title="Recent audit activity"
        subtitle="What people did last"
        actions={
          <Link to="/admin/audit" className="text-sm font-medium text-brand-600 hover:underline">
            Open audit log
          </Link>
        }
      />
      {audit.isPending ? (
        <LoadingState label="Loading the audit log…" />
      ) : audit.isError ? (
        <ErrorState title="Could not load the audit log" message={audit.error.message} onRetry={() => void audit.refetch()} />
      ) : audit.data.content.length === 0 ? (
        <p className="py-6 text-center text-sm text-ink-muted">No entries yet.</p>
      ) : (
        <ul aria-label="Recent audit activity">
          {audit.data.content.map((entry) => {
            const change = describeChange(entry)
            return (
              <li key={entry.id} className="border-b border-line py-2.5 text-sm first:pt-0 last:border-0">
                <div className="flex items-baseline justify-between gap-3">
                  <span className="min-w-0 break-words">
                    <span className="font-medium text-ink">{ACTION_LABELS[entry.action] ?? entry.action}</span>
                    {change && <span className="text-ink-muted"> ({change})</span>}
                  </span>
                  <time dateTime={entry.occurredAt} title={formatDateTime(entry.occurredAt)} className="shrink-0 text-xs text-ink-muted">
                    {formatRelativeTime(entry.occurredAt)}
                  </time>
                </div>
                <div className="mt-0.5 flex flex-wrap gap-x-1.5 text-xs text-ink-muted">
                  <span>
                    <AuditWho entry={entry} /> ·
                  </span>
                  <div className="min-w-0">
                    <AuditSubject entry={entry} />
                  </div>
                </div>
              </li>
            )
          })}
        </ul>
      )}
    </Card>
  )
}
