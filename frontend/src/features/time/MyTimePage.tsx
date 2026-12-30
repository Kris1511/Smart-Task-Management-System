import { ChevronLeft, ChevronRight, Clock } from 'lucide-react'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import type { TimeEntry } from '../../api/types'
import { Button, IconButton } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useWeekStart } from '../../utils/devicePreferences'
import { formatDuration } from '../../utils/duration'
import { addDays, parseISODate, sameDay, startOfWeek, toISODate, viewTitle, visibleDays } from '../calendar/calendarDates'
import { TaskTabs } from '../tasks/TaskTabs'
import { useMyTime } from './queries'
import { TimeEntryItem } from './TimeEntryItem'

/** The signed-in person's own time, one week at a time. The week is in the URL (`week`). */
export function MyTimePage() {
  const weekStart = useWeekStart()
  const [params, setParams] = useSearchParams()
  const [today] = useState(() => new Date())
  const first = startOfWeek(parseISODate(params.get('week')) ?? today, weekStart)
  const days = visibleDays('week', first, weekStart)
  const isThisWeek = sameDay(first, startOfWeek(today, weekStart))
  const time = useMyTime(first.toISOString(), addDays(first, 7).toISOString())

  const show = (day: Date) => {
    const next = startOfWeek(day, weekStart)
    setParams(sameDay(next, startOfWeek(today, weekStart)) ? {} : { week: toISODate(next) }, { replace: true })
  }

  const title = viewTitle('week', first, days)
  return (
    <>
      <PageHeader title="My time" description="The time you recorded on tasks. Start a timer or add time on a task's page." />
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <TaskTabs />
        <div className="flex items-center gap-1">
          <IconButton label="Previous week" className="bg-surface shadow-card" onClick={() => show(addDays(first, -7))}>
            <ChevronLeft className="h-5 w-5" />
          </IconButton>
          <IconButton label="Next week" className="bg-surface shadow-card disabled:opacity-40" disabled={isThisWeek} onClick={() => show(addDays(first, 7))}>
            <ChevronRight className="h-5 w-5" />
          </IconButton>
          {!isThisWeek && (
            <Button variant="secondary" size="sm" className="ml-1" onClick={() => show(today)}>
              This week
            </Button>
          )}
        </div>
      </div>

      <Card aria-labelledby="week-title">
        <CardHeader
          titleId="week-title"
          title={title}
          subtitle={time.data && !time.isPlaceholderData ? `${formatDuration(time.data.trackedSeconds)} recorded` : 'Loading…'}
        />
        {time.isPending || time.isPlaceholderData ? (
          <LoadingState label="Loading your time…" />
        ) : time.isError ? (
          <ErrorState title="Could not load your time" message={time.error.message} onRetry={() => void time.refetch()} />
        ) : time.data.entries.length === 0 ? (
          <EmptyState
            icon={<Clock className="h-6 w-6" />}
            title="No time recorded in this week"
            description={
              <>
                Open one of{' '}
                <Link to="/tasks/my" className="font-medium text-brand-600 hover:underline">
                  your tasks
                </Link>{' '}
                to start a timer.
              </>
            }
          />
        ) : (
          <Days days={days} entries={time.data.entries} />
        )}
      </Card>
    </>
  )
}

/** Newest day first, days without time left out. An entry belongs to the day it started on. */
function Days({ days, entries }: { days: Date[]; entries: TimeEntry[] }) {
  const format = new Intl.DateTimeFormat(undefined, { weekday: 'long', day: 'numeric', month: 'long' })
  return (
    <div className="flex flex-col gap-6">
      {[...days].reverse().map((day) => {
        const ofDay = entries.filter((e) => sameDay(new Date(e.startedAt), day))
        if (ofDay.length === 0) return null
        const name = format.format(day)
        const seconds = ofDay.reduce((sum, e) => sum + (e.seconds ?? 0), 0)
        return (
          <section key={name} aria-label={name}>
            <h3 className="mb-2 flex items-baseline justify-between border-b border-line pb-2 text-sm font-semibold text-ink">
              {name}
              <span className="tabular-nums">{formatDuration(seconds)}</span>
            </h3>
            <ul className="divide-y divide-line">
              {ofDay.map((entry) => (
                <TimeEntryItem key={entry.id} entry={entry} title={<EntryTask task={entry.task} />} withDate={false} />
              ))}
            </ul>
          </section>
        )
      })}
    </div>
  )
}

function EntryTask({ task }: { task: TimeEntry['task'] }) {
  if (!task) return <span className="text-ink-muted">A task that was deleted or that you can no longer see</span>
  return (
    <>
      <Link to={`/tasks/${task.id}`} className="font-medium text-ink hover:text-brand-600 hover:underline">
        {task.title}
      </Link>{' '}
      <span className="text-xs text-ink-muted">{task.project.name}</span>
    </>
  )
}
