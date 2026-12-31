import { keepPreviousData, useQuery, type QueryKey } from '@tanstack/react-query'
import { AlertTriangle, CheckCircle2, CircleSlash } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import type { Page, SessionEndReason, SignInRecord, SignInResult } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { Pagination } from '../../components/ui/ListControls'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { cn } from '../../utils/cn'
import { formatDateTime } from '../../utils/format'

const PAGE_SIZE = 10

const RESULTS: Record<SignInResult, { label: string; icon: ReactNode }> = {
  SIGNED_IN: { label: 'Signed in', icon: <CheckCircle2 className="text-good" /> },
  WRONG_PASSWORD: { label: 'Wrong password', icon: <CircleSlash className="text-ink-muted" /> },
  ACCOUNT_INACTIVE: { label: 'Account was not active', icon: <CircleSlash className="text-ink-muted" /> },
  // Whoever it was knew the password.
  CODE_NOT_ENTERED: { label: 'Right password, but no code', icon: <AlertTriangle className="text-serious" /> },
  WRONG_CODE: { label: 'Right password, but wrong code', icon: <AlertTriangle className="text-serious" /> },
}

const ENDINGS: Record<SessionEndReason, string> = {
  LOGOUT: 'Signed out',
  REUSE_DETECTED: 'Ended for safety, because an old key was used again,',
  ADMIN: 'Ended by an administrator',
  PASSWORD_CHANGED: 'Ended by a new password',
  ENDED_BY_USER: 'Ended from another device',
}

/** Attempts to sign in to one account, newest first. */
export function SignInHistory({ queryKey, load }: { queryKey: QueryKey; load: (page: number, size: number) => Promise<Page<SignInRecord>> }) {
  const [page, setPage] = useState(0)
  const history = useQuery({ queryKey: [...queryKey, page], queryFn: () => load(page, PAGE_SIZE), placeholderData: keepPreviousData })

  if (history.isPending) return <LoadingState label="Loading the history…" />
  if (history.isError) return <ErrorState title="Could not load the history" message={history.error.message} onRetry={() => void history.refetch()} />
  if (history.data.totalElements === 0) return <EmptyState title="No sign-ins yet" description="The next one will be listed here." />
  return (
    <div className={cn('transition-opacity', history.isPlaceholderData && 'opacity-60')}>
      <ul className="divide-y divide-line">
        {history.data.content.map((signIn) => (
          <Entry key={signIn.id} signIn={signIn} />
        ))}
      </ul>
      <Pagination {...history.data} total={history.data.totalElements} onPage={setPage} />
    </div>
  )
}

function Entry({ signIn }: { signIn: SignInRecord }) {
  const { label, icon } = RESULTS[signIn.result]
  return (
    <li className="flex gap-3 py-3 text-sm first:pt-0">
      <span aria-hidden="true" className="mt-0.5 [&>svg]:h-4 [&>svg]:w-4">
        {icon}
      </span>
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-baseline justify-between gap-x-3">
          <p className="font-medium text-ink">{label}</p>
          <time dateTime={signIn.occurredAt} className="text-xs text-ink-muted">
            {formatDateTime(signIn.occurredAt)}
          </time>
        </div>
        <p className="text-ink-muted"><Place device={signIn.device} ipAddress={signIn.ipAddress} /></p>
        {signIn.current && <Badge className="mt-1">This browser</Badge>}
        {signIn.endReason && signIn.endedAt && (
          <p className="text-xs text-ink-muted">
            {ENDINGS[signIn.endReason]} on {formatDateTime(signIn.endedAt)}
          </p>
        )}
      </div>
    </li>
  )
}

/** The device and its network address, as far as they are known. */
export function Place({ device, ipAddress }: { device: string | null; ipAddress: string | null }) {
  return (
    <>
      {device ?? 'Unknown device'}
      {ipAddress && (
        <>
          {' · '}
          <span className="break-all">{ipAddress}</span>
        </>
      )}
    </>
  )
}
