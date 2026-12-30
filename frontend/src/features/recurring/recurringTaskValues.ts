import type { RecurrenceFrequency, RecurringTask, RecurringTaskInput, TaskPriority } from '../../api/types'
import { hoursTextToMinutes, minutesToHoursText, validateHours } from '../../utils/duration'
import { parseISODate } from '../calendar/calendarDates'

export interface RecurringTaskValues {
  projectId: string
  title: string
  description: string
  /** User ID, or '' for unassigned. */
  assigneeUserId: string
  priority: TaskPriority
  /** Hours as typed, or ''. */
  estimate: string
  /** CUSTOM = every `interval` `unit`s. */
  repeats: RecurrenceFrequency | 'CUSTOM'
  interval: string
  unit: RecurrenceFrequency
  startDate: string
  endDate: string
  createDaysBefore: string
}

export type RecurringTaskErrors = Partial<Record<keyof RecurringTaskValues, string>>

export function initialValues(rule: RecurringTask | undefined, projectId: number | undefined, today: string): RecurringTaskValues {
  return {
    projectId: String(rule?.project.id ?? projectId ?? ''),
    title: rule?.title ?? '',
    description: rule?.description ?? '',
    assigneeUserId: rule?.assignee ? String(rule.assignee.id) : '',
    priority: rule?.priority ?? 'MEDIUM',
    estimate: minutesToHoursText(rule?.estimatedMinutes),
    repeats: rule ? (rule.interval === 1 ? rule.frequency : 'CUSTOM') : 'WEEKLY',
    interval: String(rule?.interval ?? 2),
    unit: rule?.frequency ?? 'WEEKLY',
    startDate: rule?.startDate ?? today,
    endDate: rule?.endDate ?? '',
    createDaysBefore: String(rule?.createDaysBefore ?? 0),
  }
}

function isWholeNumber(text: string, min: number, max: number): boolean {
  return /^\d+$/.test(text.trim()) && Number(text) >= min && Number(text) <= max
}

/** Mirrors the server's rules; `today` is given only for a new rule, which cannot start in the past. */
export function validateRecurringTask(values: RecurringTaskValues, today?: string): RecurringTaskErrors {
  const errors: RecurringTaskErrors = {}
  if (!values.projectId) errors.projectId = 'Choose a project.'
  const title = values.title.trim()
  if (!title) errors.title = 'Title is required.'
  else if (title.length > 200) errors.title = 'Title must be at most 200 characters.'
  if (values.description.trim().length > 5000) errors.description = 'Description must be at most 5000 characters.'
  const estimate = validateHours(values.estimate)
  if (estimate) errors.estimate = estimate
  if (values.repeats === 'CUSTOM' && !isWholeNumber(values.interval, 1, 365)) errors.interval = 'Enter a whole number from 1 to 365.'
  if (!parseISODate(values.startDate)) errors.startDate = 'Choose the first date.'
  else if (today && values.startDate < today) errors.startDate = 'The first date cannot be in the past.'
  if (values.endDate && values.endDate < values.startDate) errors.endDate = 'The last date cannot be before the first one.'
  if (!isWholeNumber(values.createDaysBefore, 0, 30)) errors.createDaysBefore = 'Enter a whole number from 0 to 30.'
  return errors
}

/** The part of the values that says when: also shown in words under the fields. */
export function scheduleOf(values: RecurringTaskValues): { frequency: RecurrenceFrequency; interval: number } {
  return values.repeats === 'CUSTOM' ? { frequency: values.unit, interval: Number(values.interval) } : { frequency: values.repeats, interval: 1 }
}

export function toRecurringTaskInput(values: RecurringTaskValues, timeZone: string, version?: number): RecurringTaskInput {
  return {
    projectId: Number(values.projectId),
    title: values.title.trim(),
    description: values.description.trim() || null,
    assigneeUserId: values.assigneeUserId ? Number(values.assigneeUserId) : null,
    priority: values.priority,
    estimatedMinutes: hoursTextToMinutes(values.estimate),
    ...scheduleOf(values),
    startDate: values.startDate,
    endDate: values.endDate || null,
    timeZone,
    createDaysBefore: Number(values.createDaysBefore),
    version,
  }
}
