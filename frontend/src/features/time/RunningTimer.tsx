import { Square } from 'lucide-react'
import { useCallback, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { IconButton } from '../../components/ui/Button'
import { Toast, type ToastMessage } from '../../components/ui/Toast'
import { formatDuration } from '../../utils/duration'
import { ElapsedClock } from './ElapsedClock'
import { useRunningTimer, useStopTimer } from './queries'

/** In the top bar on every page while the person's timer runs, so that it is not forgotten. */
export function RunningTimer() {
  const { data: timer } = useRunningTimer()
  const stop = useStopTimer()
  const [toast, setToast] = useState<ToastMessage | null>(null)
  const dismiss = useCallback(() => setToast(null), [])

  const doStop = async () => {
    try {
      const entry = await stop.mutateAsync(undefined)
      setToast({ tone: 'success', text: `${formatDuration(entry.seconds ?? 0)} recorded${entry.task ? ` on “${entry.task.title}”` : ''}.` })
    } catch (e) {
      setToast({ tone: 'error', text: e instanceof ApiError ? e.message : 'Could not stop the timer.' })
    }
  }

  const clock = timer && <ElapsedClock since={timer.startedAt} className="text-sm font-semibold tabular-nums" />
  return (
    <>
      {timer && (
        <div role="group" aria-label="Running timer" className="tone-dark flex h-11 shrink-0 animate-pop items-center gap-1 rounded-full pr-1 pl-3 shadow-card">
          {timer.task ? (
            <Link to={`/tasks/${timer.task.id}`} title={timer.task.title} className="flex items-center gap-2 text-ink">
              {clock}
              <span className="hidden max-w-36 truncate text-sm text-ink-muted xl:block">{timer.task.title}</span>
            </Link>
          ) : (
            clock
          )}
          <IconButton label="Stop the timer" disabled={stop.isPending} onClick={() => void doStop()}>
            <Square className="h-4 w-4 fill-current" />
          </IconButton>
        </div>
      )}
      <Toast message={toast} onDismiss={dismiss} />
    </>
  )
}
