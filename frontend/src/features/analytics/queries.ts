import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { fetchAnalytics } from '../../api/analytics'
import { fetchProductivityReport, fetchProjectReport } from '../../api/reports'
import type { PeriodQuery } from '../../api/types'
import { dashboardKey } from '../dashboard/queries'

// Under the dashboard key: every task or project write invalidates these too.

/** Disabled while the period is invalid (`query` null). */
export function useAnalytics(query: PeriodQuery | null) {
  return useQuery({
    queryKey: [...dashboardKey, 'analytics', query],
    queryFn: () => fetchAnalytics(query!),
    enabled: query !== null,
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  })
}

export function useProjectReport(query: PeriodQuery | null) {
  return useQuery({
    queryKey: [...dashboardKey, 'reports', 'projects', query],
    queryFn: () => fetchProjectReport(query!),
    enabled: query !== null,
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  })
}

export function useProductivityReport(query: PeriodQuery) {
  return useQuery({
    queryKey: [...dashboardKey, 'reports', 'productivity', query],
    queryFn: () => fetchProductivityReport(query),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  })
}
