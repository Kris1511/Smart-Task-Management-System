import { apiClient } from './client'
import type { Page, TeamMember, TeamQuery } from './types'

/** Members of the projects the caller can see (every project for admins), with their workload. */
export async function listTeam(query: TeamQuery): Promise<Page<TeamMember>> {
  const { data } = await apiClient.get<Page<TeamMember>>('/team', { params: query })
  return data
}
