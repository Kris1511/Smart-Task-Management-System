import { apiClient } from './client'
import type { DirectoryUser } from './types'

/** Active colleagues matching `q` (name, email or job title). ADMIN and PROJECT_MANAGER only. */
export async function searchDirectory(q: string, limit = 20): Promise<DirectoryUser[]> {
  const { data } = await apiClient.get<DirectoryUser[]>('/directory/users', { params: { q: q || undefined, limit } })
  return data
}
