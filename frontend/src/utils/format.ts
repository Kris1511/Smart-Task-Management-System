import type { Role, TaskPriority, TaskStatus, WorkloadStatus } from '../api/types'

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
