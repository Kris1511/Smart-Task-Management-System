import { apiClient } from './client'
import type { AnalyticsSummary, PeriodQuery } from './types'

/** Trends and totals for a period, over the projects the caller can see. */
export async function fetchAnalytics(query: PeriodQuery): Promise<AnalyticsSummary> {
  const { data } = await apiClient.get<AnalyticsSummary>('/analytics', { params: query })
  return data
}
