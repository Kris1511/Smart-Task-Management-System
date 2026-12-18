import { apiClient } from './client'
import type { DashboardSummary } from './types'

/** The browser's IANA time zone (e.g. "Asia/Kolkata"), so "today" and activity hours match the viewer. */
export function browserTimeZone(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
}

export async function fetchDashboardSummary(timeZone: string = browserTimeZone()): Promise<DashboardSummary> {
  const { data } = await apiClient.get<DashboardSummary>('/dashboard/summary', { params: { tz: timeZone } })
  return data
}
