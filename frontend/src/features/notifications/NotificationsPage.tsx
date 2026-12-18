import { AtSign, Bell, CalendarClock, CheckCheck, MessageSquare, PencilLine, RefreshCw, UserMinus, UserPlus } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import type { AppNotification, NotificationType } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { Pagination } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { cn } from '../../utils/cn'
import { formatDateTime, formatRelativeTime } from '../../utils/format'
import {
  useMarkAllNotificationsRead,
  useMarkNotificationRead,
  useNotifications,
  useUnreadNotificationCount,
} from './queries'

const PAGE_SIZE = 20

const TYPE_ICONS: Record<NotificationType, ReactNode> = {
  TASK_ASSIGNED: <UserPlus className="h-4 w-4" />,
  TASK_UNASSIGNED: <UserMinus className="h-4 w-4" />,
  TASK_STATUS_CHANGED: <RefreshCw className="h-4 w-4" />,
  TASK_UPDATED: <PencilLine className="h-4 w-4" />,
  TASK_COMMENTED: <MessageSquare className="h-4 w-4" />,
  TASK_DUE_SOON: <CalendarClock className="h-4 w-4" />,
}

export function NotificationsPage() {
  const [params, setParams] = useSearchParams()
  const unreadOnly = params.get('filter') === 'unread'
  const page = Math.max(0, Number(params.get('page')) || 0)

  const list = useNotifications({ unread: unreadOnly, page, size: PAGE_SIZE })
  const unreadCount = useUnreadNotificationCount()
  const markRead = useMarkNotificationRead()
  const markAll = useMarkAllNotificationsRead()

  const show = (next: { unread?: boolean; page?: number }) => {
    const search = new URLSearchParams()
    if (next.unread ?? unreadOnly) search.set('filter', 'unread')
    if (next.page) search.set('page', String(next.page))
    setParams(search)
  }

  const unread = unreadCount.data ?? 0
  const actionError = markAll.error ?? markRead.error

  return (
    <>
      <PageHeader
        title="Notifications"
        description="Assignments, status changes, comments and due dates on your tasks."
        actions={
          <Button
            variant="secondary"
            icon={<CheckCheck className="h-4 w-4" />}
            disabled={unread === 0}
            loading={markAll.isPending}
            onClick={() => markAll.mutate()}
          >
            Mark all as read
          </Button>
        }
      />

      <Card>
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
          <div role="group" aria-label="Show" className="flex gap-1 rounded-lg border border-line p-1">
            <FilterButton active={!unreadOnly} onClick={() => show({ unread: false, page: 0 })}>
              All
            </FilterButton>
            <FilterButton active={unreadOnly} onClick={() => show({ unread: true, page: 0 })}>
              Unread{unread > 0 && <span className="ml-1 tabular-nums">({unread})</span>}
            </FilterButton>
          </div>
        </div>

        {actionError && (
          <p role="alert" className="mb-4 rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-ink">
            {actionError instanceof ApiError ? actionError.message : 'That did not work. Please try again.'}
          </p>
        )}

        {list.isPending ? (
          <LoadingState label="Loading notifications…" />
        ) : list.isError ? (
          <ErrorState
            title="We couldn't load your notifications"
            message={list.error instanceof ApiError ? list.error.message : 'Please try again.'}
            onRetry={() => void list.refetch()}
          />
        ) : list.data.content.length === 0 ? (
          <EmptyState
            icon={<Bell className="h-6 w-6" />}
            title={unreadOnly ? 'No unread notifications' : 'No notifications yet'}
            description={
              unreadOnly
                ? "You're all caught up."
                : "You'll be told here when someone assigns you a task, changes or comments on your tasks, or a task is due soon."
            }
          />
        ) : (
          <div aria-busy={list.isFetching || undefined} className={list.isPlaceholderData ? 'opacity-60 transition-opacity' : undefined}>
            <ul className="divide-y divide-line" aria-label="Notifications">
              {list.data.content.map((n) => (
                <NotificationItem key={n.id} notification={n} onRead={() => markRead.mutate(n.id)} busy={markRead.isPending} />
              ))}
            </ul>
            <Pagination
              page={list.data.page}
              size={list.data.size}
              total={list.data.totalElements}
              totalPages={list.data.totalPages}
              onPage={(next) => show({ page: next })}
            />
          </div>
        )}
      </Card>
    </>
  )
}

function FilterButton({ active, onClick, children }: { active: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'rounded-md px-3 py-1.5 text-sm font-medium',
        active ? 'bg-brand-50 text-brand-700' : 'text-ink-muted hover:bg-page hover:text-ink',
      )}
    >
      {children}
    </button>
  )
}

function NotificationItem({ notification: n, onRead, busy }: { notification: AppNotification; onRead: () => void; busy: boolean }) {
  const target = n.referenceType === 'TASK' && n.referenceId !== null ? `/tasks/${n.referenceId}` : null
  return (
    <li className="flex gap-3 py-4">
      <span
        aria-hidden="true"
        className={cn(
          'mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-full',
          n.read ? 'bg-page text-ink-muted' : 'bg-brand-50 text-brand-600',
        )}
      >
        {TYPE_ICONS[n.type] ?? <AtSign className="h-4 w-4" />}
      </span>
      <div className="min-w-0 flex-1">
        <p className="flex items-center gap-2 text-sm">
          {!n.read && <span aria-hidden="true" className="h-2 w-2 shrink-0 rounded-full bg-brand-500" />}
          <span className={cn(n.read ? 'font-medium text-ink-muted' : 'font-semibold text-ink')}>{n.title}</span>
          {!n.read && <span className="sr-only">(unread)</span>}
        </p>
        <p className="mt-0.5 text-sm break-words text-ink">{n.message}</p>
        <p className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-ink-muted">
          <time dateTime={n.createdAt} title={formatDateTime(n.createdAt)}>
            {formatRelativeTime(n.createdAt)}
          </time>
          {target && (
            <Link
              to={target}
              onClick={() => {
                if (!n.read) onRead()
              }}
              className="font-medium text-brand-600 hover:underline"
            >
              Open task
            </Link>
          )}
        </p>
      </div>
      {!n.read && (
        <Button
          variant="ghost"
          size="sm"
          className="self-start"
          disabled={busy}
          onClick={onRead}
          aria-label={`Mark as read: ${n.message}`}
        >
          Mark as read
        </Button>
      )}
    </li>
  )
}
