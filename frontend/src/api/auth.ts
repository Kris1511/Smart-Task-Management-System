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
