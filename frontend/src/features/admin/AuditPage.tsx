import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { downloadAudit } from '../../api/admin'
import { browserTimeZone } from '../../api/dashboard'
import type { AuditEntry, AuditFilter, AuditSubjectType } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { DownloadButtons, DownloadError } from '../../components/ui/DownloadButtons'
import { FilterSelect, Pagination } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useDownload } from '../../hooks/useDownload'
import { formatDateTime } from '../../utils/format'
import { addDays, parseISODate } from '../calendar/calendarDates'
import { useProjects } from '../projects/queries'
import { AuditSubject, AuditWho } from './AuditBits'
import { ACTION_LABELS, actionsOf, AUDIT_GROUPS, describeChange } from './auditText'
import { useAllUsers, useAudit } from './queries'

const PAGE_SIZE = 50

const SUBJECTS: Record<AuditSubjectType, string> = { USER: 'Accounts', PROJECT: 'Projects', TASK: 'Tasks' }

const dateClass =
  'h-10 rounded-lg border border-line bg-surface px-3 text-sm font-normal text-ink focus:ring-2 focus:ring-brand-500/30 focus:outline-none'

/** Who did what, and when. Administrators only, on the route and in the API; nobody can change an entry. */
export function AuditPage() {
  // The filters are in the URL, so a view can be bookmarked.
  const [params, setParams] = useSearchParams()
  const from = parseISODate(params.get('from'))
  const to = parseISODate(params.get('to'))
  const action = params.get('action') ?? ''
  const subjectType = (params.get('type') ?? '') as AuditSubjectType | ''
  const userId = Number(params.get('user')) || undefined
  const projectId = Number(params.get('project')) || undefined
  const [page, setPage] = useState(0)

  const users = useAllUsers()
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })
  const downloads = useDownload()
  const auditFilter: AuditFilter = {
    from: from?.toISOString(),
    to: to ? addDays(to, 1).toISOString() : undefined, // the whole day
    projectId,
    userId,
    actions: actionsOf(action),
    subjectType: subjectType || undefined,
  }
  const audit = useAudit({ ...auditFilter, page, size: PAGE_SIZE })

  const filter = (name: string) => (value: string) => {
    setPage(0)
    setParams(
      (before) => {
        const next = new URLSearchParams(before)
        if (value) next.set(name, value)
        else next.delete(name)
        return next
      },
      { replace: true },
    )
  }
  const filtersActive = Boolean(from || to || action || subjectType || userId || projectId)

  return (
    <>
      <PageHeader
        title="Audit log"
        description="Who did what, and when. Entries cannot be changed or deleted."
        actions={
          <DownloadButtons
            name="Audit log"
            formats={['xlsx', 'pdf'] as const}
            downloads={downloads}
            fetchFile={(format) => downloadAudit(format, auditFilter, browserTimeZone())}
          />
        }
      />
      <DownloadError message={downloads.error} />
      <Card aria-label="Audit log">
        <div role="group" aria-label="Filters" className="mb-4 flex flex-wrap items-end gap-3">
          <label className="flex flex-col gap-1 text-xs font-medium text-ink-muted">
            From
            <input
              type="date"
              value={params.get('from') ?? ''}
              max={params.get('to') ?? undefined}
              onChange={(e) => filter('from')(e.target.value)}
              className={dateClass}
            />
          </label>
          <label className="flex flex-col gap-1 text-xs font-medium text-ink-muted">
            To
            <input
              type="date"
              value={params.get('to') ?? ''}
              min={params.get('from') ?? undefined}
              onChange={(e) => filter('to')(e.target.value)}
              className={dateClass}
            />
          </label>
          <FilterSelect label="Person" value={userId ? String(userId) : ''} onChange={filter('user')}>
            <option value="">Everybody</option>
            {userId && !users.data?.some((u) => u.id === userId) && <option value={userId}>User {userId}</option>}
            {users.data?.map((u) => (
              <option key={u.id} value={u.id}>
                {u.fullName}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect label="Project" value={projectId ? String(projectId) : ''} onChange={filter('project')}>
            <option value="">All projects</option>
            {projectId && !projects.data?.content.some((p) => p.id === projectId) && <option value={projectId}>Project {projectId}</option>}
            {projects.data?.content.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect label="Action" value={action} onChange={filter('action')}>
            <option value="">All actions</option>
            {AUDIT_GROUPS.map((group) => (
              <optgroup key={group.label} label={group.label}>
                <option value={`group:${group.label}`}>{group.label}: all</option>
                {Object.entries(group.actions).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </optgroup>
            ))}
          </FilterSelect>
          <FilterSelect label="About" value={subjectType} onChange={filter('type')}>
            <option value="">Everything</option>
            {Object.entries(SUBJECTS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </FilterSelect>
        </div>

        {audit.isPending ? (
          <LoadingState label="Loading the audit log…" />
        ) : audit.isError ? (
          <ErrorState title="Could not load the audit log" message={audit.error.message} onRetry={() => void audit.refetch()} />
        ) : (
          <div aria-busy={audit.isFetching || undefined} className={audit.isPlaceholderData ? 'opacity-60 transition-opacity' : undefined}>
            <DataTable
              caption="Audit log"
              columns={COLUMNS}
              rows={audit.data.content}
              rowKey={(e) => e.id}
              empty={
                <EmptyState
                  title={filtersActive ? 'No entries match these filters' : 'No entries yet'}
                  description={filtersActive ? 'Try other dates or clear the filters.' : 'What people do from now on appears here.'}
                  action={
                    filtersActive ? (
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => {
                          setPage(0)
                          setParams({}, { replace: true })
                        }}
                      >
                        Clear filters
                      </Button>
                    ) : undefined
                  }
                />
              }
            />
            <Pagination
              page={audit.data.page}
              size={audit.data.size}
              total={audit.data.totalElements}
              totalPages={audit.data.totalPages}
              onPage={setPage}
            />
          </div>
        )}
      </Card>
    </>
  )
}

const COLUMNS: Column<AuditEntry>[] = [
  { key: 'when', header: 'When', className: 'whitespace-nowrap', render: (e) => formatDateTime(e.occurredAt) },
  { key: 'who', header: 'Who', render: (e) => <AuditWho entry={e} /> },
  { key: 'what', header: 'What', render: (e) => <span className="font-medium text-ink">{ACTION_LABELS[e.action] ?? e.action}</span> },
  { key: 'subject', header: 'About', className: 'max-w-64', render: (e) => <AuditSubject entry={e} /> },
  {
    key: 'change',
    header: 'Change',
    className: 'max-w-72 break-words',
    render: (e) => describeChange(e) ?? <span className="text-ink-subtle">—</span>,
  },
  {
    key: 'request',
    header: 'Request ID',
    className: 'hidden max-w-32 break-all font-mono text-[11px] text-ink-muted 2xl:table-cell',
    render: (e) => e.requestId ?? '—',
  },
]
