import { apiClient } from './client'
import type { DashboardInsights, DashboardSummary } from './types'

/** The browser's IANA time zone (e.g. "Asia/Kolkata"), so "today" and activity hours match the viewer. */
export function browserTimeZone(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
}

export async function fetchDashboardSummary(timeZone: string = browserTimeZone()): Promise<DashboardSummary> {
  const { data } = await apiClient.get<DashboardSummary>('/dashboard/summary', { params: { tz: timeZone } })
  return data
}

/** Deadlines, trends, workload, risks and effort for the rest of the dashboard. */
export async function fetchDashboardInsights(timeZone: string = browserTimeZone()): Promise<DashboardInsights> {
  const { data } = await apiClient.get<DashboardInsights>('/dashboard/insights', { params: { tz: timeZone } })
  return data
}
