import { apiClient } from './client'
import type { LoginRequest, LoginResponse, User } from './types'

export { refreshSession } from './client'

/** `withCredentials` lets the browser store the HttpOnly refresh cookie if the API is on another origin. */
export async function login(request: LoginRequest): Promise<LoginResponse> {
  const { data } = await apiClient.post<LoginResponse>('/auth/login', request, { withCredentials: true })
  return data
}

/** Revokes the refresh-token session on the server and clears its cookie. */
export async function logout(): Promise<void> {
  await apiClient.post('/auth/logout', undefined, { withCredentials: true })
}

export async function fetchCurrentUser(): Promise<User> {
  const { data } = await apiClient.get<User>('/auth/me')
  return data
}

export interface ProfileInput {
  fullName: string
  jobTitle: string
}

/** Your own name and job title. Email and role are changed by an administrator. */
export async function updateProfile(input: ProfileInput): Promise<User> {
  const { data } = await apiClient.patch<User>('/auth/me', input)
  return data
}

/** Signs out every other session; the response is a fresh session for this browser (new refresh cookie). */
export async function changePassword(currentPassword: string, newPassword: string): Promise<LoginResponse> {
  const { data } = await apiClient.post<LoginResponse>(
    '/auth/me/password',
    { currentPassword, newPassword },
    { withCredentials: true },
  )
  return data
}
