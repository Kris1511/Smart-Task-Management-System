import type { TimeEntry, TimeEntryInput } from '../../api/types'
import { formatDateTime } from '../../utils/format'

/** What the form holds: `datetime-local` values (`YYYY-MM-DDTHH:mm`, local time) and the note. */
export interface TimeEntryValues {
  startedAt: string
  endedAt: string
  note: string
}

export type TimeEntryErrors = Partial<Record<keyof TimeEntryValues, string>>

export function toLocalInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/** An existing entry, or the last hour for a new one. */
export function initialValues(entry: TimeEntry | undefined, now: Date): TimeEntryValues {
  if (entry) {
    return {
      startedAt: toLocalInput(new Date(entry.startedAt)),
      endedAt: entry.endedAt ? toLocalInput(new Date(entry.endedAt)) : '',
      note: entry.note ?? '',
    }
  }
  return { startedAt: toLocalInput(new Date(now.getTime() - 3_600_000)), endedAt: toLocalInput(now), note: '' }
}

/** Mirrors the server's rules that need no other data. */
export function validateTimeEntry(values: TimeEntryValues): TimeEntryErrors {
  const errors: TimeEntryErrors = {}
  if (!values.startedAt) errors.startedAt = 'Enter when you started.'
  if (!values.endedAt) errors.endedAt = 'Enter when you stopped.'
  else if (values.startedAt && values.endedAt <= values.startedAt) errors.endedAt = 'The end must be after the start.'
  if (values.note.trim().length > 255) errors.note = 'The note can be at most 255 characters.'
  return errors
}

/** A time that was not touched keeps its seconds, which the form does not show. */
export function toTimeEntryInput(values: TimeEntryValues, entry?: TimeEntry): TimeEntryInput {
  const instant = (text: string, original: string | null | undefined) =>
    original && toLocalInput(new Date(original)) === text ? original : new Date(text).toISOString()
  return {
    startedAt: instant(values.startedAt, entry?.startedAt),
    endedAt: instant(values.endedAt, entry?.endedAt),
    note: values.note.trim() || null,
  }
}

/** "30 Dec 2026, 9:00 am – 10:30 am"; the end's date only if it is another day. */
export function formatPeriod(entry: Pick<TimeEntry, 'startedAt' | 'endedAt'>, { withDate = true }: { withDate?: boolean } = {}): string {
  const start = new Date(entry.startedAt)
  const time = new Intl.DateTimeFormat(undefined, { timeStyle: 'short' })
  const from = withDate ? formatDateTime(entry.startedAt) : time.format(start)
  if (!entry.endedAt) return `since ${from}`
  const end = new Date(entry.endedAt)
  return `${from} – ${start.toDateString() === end.toDateString() ? time.format(end) : formatDateTime(entry.endedAt)}`
}
