import { AlertCircle, ChevronLeft, ChevronRight } from 'lucide-react'
import { useMemo, useState, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import type { Task, TaskQuery } from '../../api/types'
import { PriorityBadge, StatusBadge } from '../../components/ui/Badge'
import { Button, IconButton } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { FilterSelect } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { PRIORITY_COLORS } from '../../config/chartColors'
import { cn } from '../../utils/cn'
import { useWeekStart } from '../../utils/devicePreferences'
import { PRIORITY_LABELS, STATUS_LABELS } from '../../utils/format'
import { useProjects } from '../projects/queries'
import { useTasks } from '../tasks/queries'
import {
  parseISODate,
  sameDay,
  startOfDay,
  step,
  toISODate,
  viewTitle,
  visibleDays,
  visibleRange,
  weekdayNames,
  type CalendarView,
} from './calendarDates'

/** The task API's largest page. A busier period shows a notice instead of silently dropping tasks. */
const MAX_TASKS = 100
/** Task chips per month cell before "+N more". */
const MONTH_CELL_LIMIT = 3
const VIEWS: { value: CalendarView; label: string }[] = [
  { value: 'month', label: 'Month' },
  { value: 'week', label: 'Week' },
  { value: 'day', label: 'Day' },
]

/** SRS: tasks and deadlines by day, week and month, in the user's local time zone; open a task from its entry. */
export function CalendarPage() {
  const [params, setParams] = useSearchParams()
  const weekStart = useWeekStart()
  const view: CalendarView = params.get('view') === 'week' || params.get('view') === 'day' ? (params.get('view') as CalendarView) : 'month'
  // Read the clock once per visit, not on every render.
  const [today] = useState(() => startOfDay(new Date()))
  const anchor = parseISODate(params.get('date')) ?? today
  const mine = params.get('mine') === '1'
  const showDone = params.get('done') !== '0'
  const projectId = Number(params.get('project')) || undefined

  const update = (changes: Record<string, string | null>) => {
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        for (const [key, value] of Object.entries(changes)) {
          if (value === null) next.delete(key)
          else next.set(key, value)
        }
        return next
      },
      { replace: true },
    )
  }

  const days = visibleDays(view, anchor, weekStart)
  const query: TaskQuery = {
    ...visibleRange(days),
    assignee: mine ? 'me' : undefined,
    projectId,
    page: 0,
    size: MAX_TASKS,
    sort: 'dueAt,asc',
  }
  const tasks = useTasks(query)
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })

  const byDay = useMemo(() => {
    const map = new Map<string, Task[]>()
    for (const task of tasks.data?.content ?? []) {
      if (!task.dueAt || (!showDone && task.status === 'DONE')) continue
      const key = toISODate(new Date(task.dueAt))
      map.set(key, [...(map.get(key) ?? []), task])
    }
    return map
  }, [tasks.data, showDone])

  const timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone
  const title = viewTitle(view, anchor, days)
  const shown = [...byDay.values()].reduce((n, list) => n + list.length, 0)

  return (
    <div>
      <PageHeader title="Calendar" description={`Task due dates in your time zone (${timeZone}).`} />
      <Card>
        <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
          <div className="flex items-center gap-2">
            <IconButton label={`Previous ${view}`} onClick={() => update({ date: toISODate(step(view, anchor, -1)) })}>
              <ChevronLeft className="h-4 w-4" />
            </IconButton>
            <Button variant="secondary" size="sm" onClick={() => update({ date: null })}>
              Today
            </Button>
            <IconButton label={`Next ${view}`} onClick={() => update({ date: toISODate(step(view, anchor, 1)) })}>
              <ChevronRight className="h-4 w-4" />
            </IconButton>
            <h2 className="ml-2 text-lg font-semibold text-ink" aria-live="polite">
              {title}
            </h2>
          </div>
          <div role="group" aria-label="View" className="flex gap-1 rounded-full bg-canvas p-1">
            {VIEWS.map((v) => (
              <button
                key={v.value}
                type="button"
                aria-pressed={view === v.value}
                onClick={() => update({ view: v.value === 'month' ? null : v.value })}
                className={cn(
                  'rounded-full px-4 py-1.5 text-sm font-medium transition-colors duration-200',
                  view === v.value ? 'bg-brand-500 text-on-brand' : 'text-ink-muted hover:bg-page hover:text-ink',
                )}
              >
                {v.label}
              </button>
            ))}
          </div>
        </div>

        <div className="mb-4 flex flex-wrap items-end gap-4">
          <FilterSelect label="Project" value={projectId ? String(projectId) : ''} onChange={(v) => update({ project: v || null })}>
            <option value="">All my projects</option>
            {projects.data?.content.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </FilterSelect>
          <Toggle checked={mine} onChange={(on) => update({ mine: on ? '1' : null })}>
            Only tasks assigned to me
          </Toggle>
          <Toggle checked={showDone} onChange={(on) => update({ done: on ? null : '0' })}>
            Show completed
          </Toggle>
        </div>

        {tasks.data && tasks.data.totalElements > tasks.data.content.length && (
          <p role="status" className="mb-3 flex items-center gap-2 rounded-lg border border-warning/40 bg-warning/10 px-3 py-2 text-sm text-ink">
            <AlertCircle className="h-4 w-4 shrink-0" aria-hidden="true" />
            Showing the first {tasks.data.content.length} of {tasks.data.totalElements} tasks in this period. Choose a
            project, a shorter view or only your tasks to see the rest.
          </p>
        )}

        {tasks.isPending ? (
          <LoadingState label="Loading calendar…" />
        ) : tasks.isError ? (
          <ErrorState
            title="We couldn't load the calendar"
            message={tasks.error instanceof ApiError ? tasks.error.message : 'Please try again.'}
            onRetry={() => void tasks.refetch()}
          />
        ) : (
          <div aria-busy={tasks.isFetching || undefined} className={tasks.isPlaceholderData ? 'opacity-60 transition-opacity' : undefined}>
            <p className="sr-only" role="status">
              {shown === 0 ? 'No tasks due in this period.' : `${shown} tasks due in this period.`}
            </p>
            {view === 'month' ? (
              <MonthGrid
                days={days}
                anchor={anchor}
                today={today}
                weekStart={weekStart}
                byDay={byDay}
                onShowDay={(day) => update({ view: 'day', date: toISODate(day) })}
              />
            ) : view === 'week' ? (
              <WeekColumns days={days} today={today} byDay={byDay} />
            ) : (
              <DayList day={days[0]} tasks={byDay.get(toISODate(days[0])) ?? []} />
            )}
          </div>
        )}
      </Card>
    </div>
  )
}

function Toggle({ checked, onChange, children }: { checked: boolean; onChange: (on: boolean) => void; children: ReactNode }) {
  return (
    <label className="flex h-10 items-center gap-2 text-sm text-ink">
      <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} className="h-4 w-4 accent-brand-500" />
      {children}
    </label>
  )
}

const dayLabel = new Intl.DateTimeFormat(undefined, { weekday: 'long', day: 'numeric', month: 'long' })

function countLabel(day: Date, count: number): string {
  return `${dayLabel.format(day)}, ${count === 0 ? 'no tasks' : count === 1 ? '1 task' : `${count} tasks`}`
}

function MonthGrid({
  days,
  anchor,
  today,
  weekStart,
  byDay,
  onShowDay,
}: {
  days: Date[]
  anchor: Date
  today: Date
  weekStart: 0 | 1
  byDay: Map<string, Task[]>
  onShowDay: (day: Date) => void
}) {
  const names = weekdayNames(weekStart)
  return (
    // `relative` keeps the visually hidden labels (absolutely positioned) inside the scroll area; without it
    // they escape the clip and widen the whole page on phones.
    <div className="relative overflow-x-auto">
      <div className="min-w-[44rem]">
        <div aria-hidden="true" className="grid grid-cols-7 border-b border-line pb-2 text-center text-xs font-medium text-ink-muted">
          {names.map((n) => (
            <span key={n.long}>{n.short}</span>
          ))}
        </div>
        <ol className="grid grid-cols-7 border-l border-line" aria-label="Days">
          {days.map((day) => {
            const list = byDay.get(toISODate(day)) ?? []
            const outside = day.getMonth() !== anchor.getMonth()
            const isToday = sameDay(day, today)
            return (
              <li
                key={day.getTime()}
                aria-label={countLabel(day, list.length)}
                className={cn('flex min-h-28 flex-col gap-1 border-r border-b border-line p-1.5', outside && 'bg-page/60')}
              >
                <span
                  aria-hidden="true"
                  className={cn(
                    'flex h-6 w-6 items-center justify-center rounded-full text-xs tabular-nums',
                    isToday ? 'bg-brand-500 font-semibold text-on-brand' : outside ? 'text-ink-muted' : 'text-ink',
                  )}
                >
                  {day.getDate()}
                </span>
                {isToday && <span className="sr-only">Today</span>}
                <ul className="flex flex-col gap-1">
                  {list.slice(0, MONTH_CELL_LIMIT).map((task) => (
                    <li key={task.id}>
                      <TaskChip task={task} />
                    </li>
                  ))}
                </ul>
                {list.length > MONTH_CELL_LIMIT && (
                  <button
                    type="button"
                    onClick={() => onShowDay(day)}
                    className="self-start rounded px-1 text-xs font-medium text-brand-600 hover:underline"
                  >
                    +{list.length - MONTH_CELL_LIMIT} more<span className="sr-only"> on {dayLabel.format(day)}</span>
                  </button>
                )}
              </li>
            )
          })}
        </ol>
      </div>
    </div>
  )
}

function WeekColumns({ days, today, byDay }: { days: Date[]; today: Date; byDay: Map<string, Task[]> }) {
  const short = new Intl.DateTimeFormat(undefined, { weekday: 'short', day: 'numeric' })
  return (
    <ol className="grid gap-3 md:grid-cols-7" aria-label="Days">
      {days.map((day) => {
        const list = byDay.get(toISODate(day)) ?? []
        const isToday = sameDay(day, today)
        return (
          <li key={day.getTime()} aria-label={countLabel(day, list.length)} className="flex min-w-0 flex-col gap-2 rounded-lg border border-line p-2">
            <span aria-hidden="true" className={cn('text-sm font-medium', isToday ? 'text-brand-600' : 'text-ink')}>
              {short.format(day)}
              {isToday && ' · Today'}
            </span>
            {list.length === 0 ? (
              <span className="text-xs text-ink-muted">Nothing due</span>
            ) : (
              <ul className="flex flex-col gap-1">
                {list.map((task) => (
                  <li key={task.id}>
                    <TaskChip task={task} />
                  </li>
                ))}
              </ul>
            )}
          </li>
        )
      })}
    </ol>
  )
}

function DayList({ day, tasks }: { day: Date; tasks: Task[] }) {
  if (tasks.length === 0) {
    return <p className="py-10 text-center text-sm text-ink-muted">Nothing is due on {dayLabel.format(day)}.</p>
  }
  return (
    <ul className="divide-y divide-line" aria-label={countLabel(day, tasks.length)}>
      {tasks.map((task) => (
        <li key={task.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
          <div className="min-w-0">
            <Link to={`/tasks/${task.id}`} className="font-medium break-words text-ink hover:text-brand-600 hover:underline">
              {task.title}
            </Link>
            <p className="text-xs text-ink-muted">
              {task.project.name} · {task.assignee ? task.assignee.fullName : 'Unassigned'}
              {task.overdue && <span className="ml-2 font-medium text-critical-ink">Overdue</span>}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <PriorityBadge priority={task.priority} />
            <StatusBadge status={task.status} />
          </div>
        </li>
      ))}
    </ul>
  )
}

/** One task in a month cell or week column. Priority is shown by colour and in the accessible name. */
function TaskChip({ task }: { task: Task }) {
  const done = task.status === 'DONE'
  return (
    <Link
      to={`/tasks/${task.id}`}
      title={`${task.title} — ${PRIORITY_LABELS[task.priority]} priority, ${STATUS_LABELS[task.status]}`}
      aria-label={`${task.title}, ${PRIORITY_LABELS[task.priority]} priority, ${STATUS_LABELS[task.status]}${task.overdue ? ', overdue' : ''}`}
      className={cn(
        'flex items-center gap-1.5 rounded-md border px-1.5 py-1 text-xs transition hover:-translate-y-px hover:border-brand-500',
        task.overdue ? 'border-critical/40 bg-critical/5' : 'border-line bg-surface',
      )}
    >
      <span aria-hidden="true" className="h-2 w-2 shrink-0 rounded-full" style={{ backgroundColor: PRIORITY_COLORS[task.priority] }} />
      <span className={cn('truncate', done ? 'text-ink-muted line-through' : 'text-ink')}>{task.title}</span>
    </Link>
  )
}
