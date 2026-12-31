import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { MonitorSmartphone } from 'lucide-react'
import { useState } from 'react'
import { endOtherSessions, endSession, listSessions } from '../../api/auth'
import type { AccountSession } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime, formatRelativeTime } from '../../utils/format'
import { Place } from './SignInHistory'

/** Where the person is signed in. Every session but the present one can be ended from here. */
export function SessionsCard({ onDone }: { onDone: (notice: string) => void }) {
  const queryClient = useQueryClient()
  const [confirming, setConfirming] = useState(false)
  const sessions = useQuery({ queryKey: ['account', 'sessions'], queryFn: listSessions })
  // Also after a failure: perhaps the session has ended already. The history shows how it ended.
  const onSettled = () => queryClient.invalidateQueries({ queryKey: ['account'] })
  const endOne = useMutation({
    mutationFn: (session: AccountSession) => endSession(session.id),
    onSuccess: (_, session) => onDone(`${session.device ?? 'The other device'} was signed out.`),
    onSettled,
  })
  const endOthers = useMutation({
    mutationFn: endOtherSessions,
    onSuccess: () => onDone('You are now signed in only here.'),
    onSettled: () => {
      setConfirming(false)
      return onSettled()
    },
  })
  const failure = endOne.error ?? endOthers.error

  return (
    <Card aria-labelledby="sessions">
      <CardHeader
        titleId="sessions"
        title={
          <span className="flex items-center gap-2">
            <MonitorSmartphone className="h-4 w-4 text-ink-muted" aria-hidden="true" />
            Where you are signed in
          </span>
        }
        subtitle="Signing a device out takes effect at once."
      />
      {failure && (
        <p role="alert" className="mb-3 text-sm text-critical-ink">
          {failure.message}
        </p>
      )}
      {sessions.isPending ? (
        <LoadingState label="Loading your sessions…" />
      ) : sessions.isError ? (
        <ErrorState title="Could not load your sessions" message={sessions.error.message} onRetry={() => void sessions.refetch()} />
      ) : (
        <>
          <ul className="divide-y divide-line">
            {sessions.data.map((session) => (
              <li key={session.id} className="flex items-center justify-between gap-3 py-3 text-sm first:pt-0">
                <div className="min-w-0">
                  <p className="font-medium text-ink"><Place device={session.device} ipAddress={session.ipAddress} /></p>
                  <p className="text-xs text-ink-muted">
                    {session.signedInAt && <>Signed in {formatDateTime(session.signedInAt)} · </>}
                    {session.current ? 'active now' : `last active ${formatRelativeTime(session.lastActiveAt)}`}
                  </p>
                </div>
                {session.current ? (
                  <Badge>This browser</Badge>
                ) : (
                  <Button
                    variant="secondary"
                    size="sm"
                    className="shrink-0"
                    aria-label={`Sign out ${session.device ?? 'the unknown device'}`}
                    loading={endOne.isPending && endOne.variables.id === session.id}
                    disabled={endOne.isPending}
                    onClick={() => endOne.mutate(session)}
                  >
                    Sign out
                  </Button>
                )}
              </li>
            ))}
          </ul>
          {sessions.data.some((s) => !s.current) && (
            <Button variant="secondary" size="sm" className="mt-3" onClick={() => setConfirming(true)}>
              Sign out everywhere else
            </Button>
          )}
        </>
      )}
      <ConfirmDialog
        open={confirming}
        title="Sign out everywhere else?"
        message="All your other browsers and devices have to sign in again. You stay signed in here."
        confirmLabel="Sign out everywhere else"
        loading={endOthers.isPending}
        onConfirm={() => endOthers.mutate()}
        onCancel={() => setConfirming(false)}
      />
    </Card>
  )
}
