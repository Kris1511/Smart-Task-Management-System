import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { listTeam } from '../../api/team'
import type { TeamQuery } from '../../api/types'
import { dashboardKey } from '../dashboard/queries'

/** Under the dashboard key, so membership and task changes refresh the workload figures. */
export function useTeam(query: TeamQuery, enabled = true) {
  return useQuery({
    queryKey: [...dashboardKey, 'team', query],
    queryFn: () => listTeam(query),
    placeholderData: keepPreviousData,
    enabled,
  })
}
