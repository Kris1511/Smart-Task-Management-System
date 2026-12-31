import { apiClient } from './client'
import type { CreateUserRequest, Page, SignInRecord, UpdateUserRequest, User, UserQuery } from './types'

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

/** For somebody who cannot get the codes any more. */
export async function disableUserTwoFactor(id: number): Promise<User> {
  const { data } = await apiClient.delete<User>(`/users/${id}/two-factor`)
  return data
}

/** Attempts to sign in to the account, newest first. */
export async function listUserSignIns(id: number, page: number, size: number): Promise<Page<SignInRecord>> {
  const { data } = await apiClient.get<Page<SignInRecord>>(`/users/${id}/sign-ins`, { params: { page, size } })
  return data
}
