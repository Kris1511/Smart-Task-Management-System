import { apiClient } from './client'
import type { CreateUserRequest, Page, UpdateUserRequest, User, UserQuery } from './types'

/** ADMIN-only endpoints; the backend answers 403 for anyone else. */
export async function listUsers(query: UserQuery): Promise<Page<User>> {
  const { data } = await apiClient.get<Page<User>>('/users', { params: query })
  return data
}

export async function createUser(request: CreateUserRequest): Promise<User> {
  const { data } = await apiClient.post<User>('/users', request)
  return data
}

export async function updateUser(id: number, request: UpdateUserRequest): Promise<User> {
  const { data } = await apiClient.patch<User>(`/users/${id}`, request)
  return data
}

export async function resetUserPassword(id: number, password: string): Promise<void> {
  await apiClient.post(`/users/${id}/password`, { password })
}
