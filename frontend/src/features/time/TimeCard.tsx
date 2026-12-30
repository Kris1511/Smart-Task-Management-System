import { Play, Plus, Square } from 'lucide-react'
import { useState } from 'react'
import { ApiError } from '../../api/client'
import type { Task, TaskTime } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { formatDuration, formatMinutes } from '../../utils/duration'
import { percentOf } from '../../utils/format'
import { ElapsedClock } from './ElapsedClock'
import { useRunningTimer, useStartTimer, useStopTimer, useTaskTime } from './queries'
import { TimeEntryDialog } from './TimeEntryDialog'
import { TimeEntryItem } from './TimeEntryItem'

const FIRST_ENTRIES = 5

/** Time spent on a task: total against the estimate, the timer, and single entries. */
export function TimeCard({ task }: { task: Task }) {
  const time = useTaskTime(task.id)
  const [adding, setAdding] = useState(false)

  return (
    <Card aria-labelledby="time-title">
      <CardHeader title="Time" titleId="time-title" />
      {time.isPending ? (
        <LoadingState label="Loading time…" />
      ) : time.isError ? (
        <ErrorState title="Could not load the time" message={time.error.message} onRetry={() => void time.refetch()} />
      ) : (
        <>
          <Total seconds={time.data.trackedSeconds} estimatedMinutes={task.estimatedMinutes} />
          <Timer taskId={task.id} canTrack={time.data.canTrack} onAdd={() => setAdding(true)} />
          <Entries time={time.data} />
        </>
      )}
      {adding && <TimeEntryDialog taskId={task.id} taskTitle={task.title} onClose={() => setAdding(false)} />}
    </Card>
  )
}

function Total({ seconds, estimatedMinutes }: { seconds: number; estimatedMinutes: number | null }) {
  const percent = estimatedMinutes ? percentOf(seconds, estimatedMinutes * 60) : null
  const over = percent !== null && percent > 100
  return (
    <div>
      <p className="text-sm text-ink-muted">
        <span className="text-2xl font-semibold tracking-tight text-ink">{formatDuration(seconds)}</span>
        {estimatedMinutes ? ` of ${formatMinutes(estimatedMinutes)} estimated` : ' recorded'}
      </p>
      {percent !== null && (
        <>
          <div
            role="progressbar"
            aria-label="Recorded time against the estimate"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={Math.min(percent, 100)}
            aria-valuetext={`${percent}% of the estimate`}
            className="mt-2 h-2 overflow-hidden rounded-full bg-line"
          >
            <div className={over ? 'h-full rounded-full bg-critical' : 'h-full rounded-full bg-brand-500'} style={{ width: `${Math.min(percent, 100)}%` }} />
          </div>
          {over && (
            <p className="mt-1 text-xs font-medium text-critical-ink">{formatDuration(seconds - estimatedMinutes! * 60)} over the estimate</p>
          )}
        </>
      )}
    </div>
  )
}

function Timer({ taskId, canTrack, onAdd }: { taskId: number; canTrack: boolean; onAdd: () => void }) {
  const timer = useRunningTimer()
  const start = useStartTimer()
  const stop = useStopTimer()
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const running = timer.data ?? null
  const here = running !== null && running.task?.id === taskId

  const run = async (action: () => Promise<unknown>) => {
    setError(null)
    try {
      await action()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong. Please try again.')
    }
    setAsking(false)
  }

  if (!canTrack && !here) return null
  return (
    <div className="mt-4">
      <div className="flex flex-wrap items-center gap-2">
        {here ? (
          <Button size="sm" icon={<Square className="h-3.5 w-3.5" aria-hidden="true" />} loading={stop.isPending} onClick={() => void run(() => stop.mutateAsync(undefined))}>
            Stop timer
          </Button>
        ) : (
          <Button
            size="sm"
            icon={<Play className="h-3.5 w-3.5" aria-hidden="true" />}
            loading={start.isPending}
            disabled={timer.isPending}
            onClick={() => (running ? setAsking(true) : void run(() => start.mutateAsync({ taskId })))}
          >
            Start timer
          </Button>
        )}
        {canTrack && (
          <Button size="sm" variant="secondary" icon={<Plus className="h-3.5 w-3.5" aria-hidden="true" />} onClick={onAdd}>
            Add time
          </Button>
        )}
        {here && <ElapsedClock since={running.startedAt} className="text-sm font-medium text-ink tabular-nums" />}
      </div>
      {error && (
        <p role="alert" className="mt-2 text-sm text-critical-ink">
          {error}
        </p>
      )}
      {asking && running && (
        <ConfirmDialog
          open
          title="Switch the timer to this task?"
          message={`Your timer is running on ${running.task ? `“${running.task.title}”` : 'a task you can no longer see'}. It stops there, that time is recorded, and it starts again here.`}
          confirmLabel="Stop and start here"
          loading={start.isPending}
          onConfirm={() => void run(() => start.mutateAsync({ taskId, stopRunning: true }))}
          onCancel={() => setAsking(false)}
        />
      )}
    </div>
  )
}

function Entries({ time }: { time: TaskTime }) {
  const [all, setAll] = useState(false)
  if (time.entries.length === 0) {
    // Members see the total of everybody, but only their own entries.
    return <p className="mt-4 text-sm text-ink-subtle">{time.trackedSeconds > 0 ? 'You have not recorded time here yet.' : 'No time recorded yet.'}</p>
  }
  const shown = all ? time.entries : time.entries.slice(0, FIRST_ENTRIES)
  return (
    <div className="mt-4 border-t border-line pt-3">
      <ul aria-label="Time entries" className="divide-y divide-line">
        {shown.map((entry) => (
          <TimeEntryItem key={entry.id} entry={entry} title={entry.person.fullName} />
        ))}
      </ul>
      {time.entries.length > FIRST_ENTRIES && (
        <Button size="sm" variant="ghost" className="mt-2" onClick={() => setAll((v) => !v)}>
          {all ? 'Show fewer' : `Show all ${time.entries.length}`}
        </Button>
      )}
    </div>
  )
}
