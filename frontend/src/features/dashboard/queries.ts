import { useQuery } from '@tanstack/react-query'
import { fetchDashboardInsights } from '../../api/dashboard'

/** Dashboard, team, analytics and report queries live under this key; task and project writes invalidate it. */
export const dashboardKey = ['dashboard'] as const

export const dashboardQueryKey = (timeZone: string) => [...dashboardKey, 'summary', timeZone] as const

export function useDashboardInsights(timeZone: string) {
  return useQuery({
    queryKey: [...dashboardKey, 'insights', timeZone],
    queryFn: () => fetchDashboardInsights(timeZone),
    staleTime: 30_000,
  })
}
