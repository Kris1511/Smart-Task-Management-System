import type { RecurrenceFrequency, RecurringTask } from '../../api/types'

const UNITS: Record<RecurrenceFrequency, string> = { DAILY: 'day', WEEKLY: 'week', MONTHLY: 'month' }

/** Every date is counted from the start date, so the weekday or day of the month comes from there. */
export function describeSchedule({ frequency, interval, startDate }: Pick<RecurringTask, 'frequency' | 'interval' | 'startDate'>): string {
  const every = interval === 1 ? `Every ${UNITS[frequency]}` : `Every ${interval} ${UNITS[frequency]}s`
  if (frequency === 'DAILY') return every
  const [year, month, day] = startDate.split('-').map(Number)
  if (frequency === 'WEEKLY') {
    return `${every} on ${new Intl.DateTimeFormat(undefined, { weekday: 'long' }).format(new Date(year, month - 1, day))}`
  }
  return `${every} on day ${day}${day > 28 ? ' (or the last day of a shorter month)' : ''}`
}
