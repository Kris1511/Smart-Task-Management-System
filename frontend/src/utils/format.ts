import type { ProjectRole, ProjectStatus, Role, TaskPriority, TaskStatus, WorkloadStatus } from '../api/types'

export const STATUS_LABELS: Record<TaskStatus, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  IN_REVIEW: 'In review',
  DONE: 'Done',
  BLOCKED: 'Blocked',
}

export const PRIORITY_LABELS: Record<TaskPriority, string> = {
  LOW: 'Low',
  MEDIUM: 'Medium',
  HIGH: 'High',
  URGENT: 'Urgent',
}

export const ROLE_LABELS: Record<Role, string> = {
  ADMIN: 'Administrator',
  PROJECT_MANAGER: 'Project Manager',
  EMPLOYEE: 'Employee',
}

export const PROJECT_STATUS_LABELS: Record<ProjectStatus, string> = {
  PLANNING: 'Planning',
  ACTIVE: 'Active',
  ON_HOLD: 'On hold',
  COMPLETED: 'Completed',
}

export const PROJECT_ROLE_LABELS: Record<ProjectRole, string> = {
  OWNER: 'Owner',
  MANAGER: 'Manager',
  MEMBER: 'Member',
}

export const WORKLOAD_LABELS: Record<WorkloadStatus, string> = {
  LIGHT: 'Light',
  BALANCED: 'Balanced',
  HIGH: 'High load',
  OVERLOADED: 'Overloaded',
}

/** Formats a UTC ISO timestamp in the user's local timezone. */
export function formatDateTime(iso: string, locale?: string): string {
  return new Intl.DateTimeFormat(locale, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso))
}

export function formatDate(iso: string, locale?: string): string {
  return new Intl.DateTimeFormat(locale, { dateStyle: 'medium' }).format(new Date(iso))
}

/**
 * Formats a calendar date (`YYYY-MM-DD`, no time zone) without shifting it a day:
 * `new Date('2027-01-04')` would be UTC midnight and show 3 Jan west of Greenwich.
 */
export function formatCalendarDate(isoDate: string, locale?: string): string {
  const [year, month, day] = isoDate.split('-').map(Number)
  return new Intl.DateTimeFormat(locale, { dateStyle: 'medium' }).format(new Date(year, month - 1, day))
}

/** "4 Jan 2027 – 31 Mar 2027", "From 4 Jan 2027", "Until …" or null when neither date is set. */
export function formatDateRange(start: string | null, end: string | null, locale?: string): string | null {
  if (start && end) return `${formatCalendarDate(start, locale)} – ${formatCalendarDate(end, locale)}`
  if (start) return `From ${formatCalendarDate(start, locale)}`
  if (end) return `Until ${formatCalendarDate(end, locale)}`
  return null
}

/** `YYYY-MM-DD` for a Date, in local time. */
function toIsoDate(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/**
 * Due dates are picked as calendar days and stored as instants: the end of that day in the user's
 * timezone, so a task "due 31 Jan" is overdue only once 31 Jan is over where the user is.
 */
export function dueDateToInstant(isoDate: string): string {
  const [year, month, day] = isoDate.split('-').map(Number)
  return new Date(year, month - 1, day, 23, 59, 59).toISOString()
}

/** The local calendar day (`YYYY-MM-DD`) of a stored due instant — the inverse of `dueDateToInstant`. */
export function instantToDueDate(iso: string): string {
  return toIsoDate(new Date(iso))
}

/** Start of the local day `offsetDays` from today, as a UTC ISO instant (for due-date filters). */
export function startOfLocalDay(offsetDays = 0, now: Date = new Date()): string {
  return new Date(now.getFullYear(), now.getMonth(), now.getDate() + offsetDays).toISOString()
}

/** 0.823 → "82%" */
export function formatPercent(ratio: number, fractionDigits = 0): string {
  return `${(ratio * 100).toFixed(fractionDigits)}%`
}

/** Share of a total as a whole-number percentage; 0 when the total is 0. */
export function percentOf(value: number, total: number): number {
  return total === 0 ? 0 : Math.round((value / total) * 100)
}

export function initials(fullName: string): string {
  const parts = fullName.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) return '?'
  const first = parts[0][0]
  const last = parts.length > 1 ? parts[parts.length - 1][0] : ''
  return (first + last).toUpperCase()
}

/** "Welcome back, Alex" — first name only. */
export function firstName(fullName: string): string {
  return fullName.trim().split(/\s+/)[0] ?? fullName
}

const RELATIVE_UNITS: [Intl.RelativeTimeFormatUnit, number][] = [
  ['year', 365 * 24 * 3600],
  ['month', 30 * 24 * 3600],
  ['week', 7 * 24 * 3600],
  ['day', 24 * 3600],
  ['hour', 3600],
  ['minute', 60],
]

/** "5 minutes ago", "yesterday", "just now" (under a minute). */
export function formatRelativeTime(iso: string, now: Date = new Date(), locale?: string): string {
  const seconds = Math.round((new Date(iso).getTime() - now.getTime()) / 1000)
  const format = new Intl.RelativeTimeFormat(locale, { numeric: 'auto' })
  for (const [unit, size] of RELATIVE_UNITS) {
    if (Math.abs(seconds) >= size) return format.format(Math.trunc(seconds / size), unit)
  }
  return 'just now'
}
