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
