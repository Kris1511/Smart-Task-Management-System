import { apiClient } from './client'
import type { AccountSession, LoginRequest, LoginResponse, Page, SignInRecord, TwoFactorChallenge, User } from './types'

export { refreshSession } from './client'

/** `withCredentials` lets the browser store the HttpOnly refresh cookie if the API is on another origin. */
export async function login(request: LoginRequest): Promise<LoginResponse | TwoFactorChallenge> {
  const { data } = await apiClient.post<LoginResponse | TwoFactorChallenge>('/auth/login', request, { withCredentials: true })
  return data
}

/** The second step with two-factor sign-in. */
export async function loginWithCode(challenge: string, code: string): Promise<LoginResponse> {
  const { data } = await apiClient.post<LoginResponse>('/auth/login/code', { challenge, code }, { withCredentials: true })
  return data
}

export async function resendLoginCode(challenge: string): Promise<TwoFactorChallenge> {
  const { data } = await apiClient.post<TwoFactorChallenge>('/auth/login/code/resend', { challenge })
  return data
}

/** Sends an email with a link, if there is such an account. The answer does not tell. */
export async function requestPasswordReset(email: string): Promise<void> {
  await apiClient.post('/auth/password/forgot', { email })
}

/** With the token from the link. Ends every session of the account. */
export async function choosePassword(token: string, password: string): Promise<void> {
  await apiClient.post('/auth/password/reset', { token, password })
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

/** Sends a code by email; two-factor sign-in is turned on with it. */
export async function requestTwoFactorCode(): Promise<TwoFactorChallenge> {
  const { data } = await apiClient.post<TwoFactorChallenge>('/auth/me/two-factor/code')
  return data
}

export async function resendTwoFactorCode(challenge: string): Promise<TwoFactorChallenge> {
  const { data } = await apiClient.post<TwoFactorChallenge>('/auth/me/two-factor/code/resend', { challenge })
  return data
}

export async function enableTwoFactor(challenge: string, code: string): Promise<User> {
  const { data } = await apiClient.put<User>('/auth/me/two-factor', { challenge, code })
  return data
}

export async function disableTwoFactor(password: string): Promise<User> {
  const { data } = await apiClient.post<User>('/auth/me/two-factor/disable', { password })
  return data
}

/** Where you are signed in, this browser first. */
export async function listSessions(): Promise<AccountSession[]> {
  const { data } = await apiClient.get<AccountSession[]>('/auth/me/sessions')
  return data
}

export async function endSession(id: string): Promise<void> {
  await apiClient.delete(`/auth/me/sessions/${encodeURIComponent(id)}`)
}

/** Ends all sessions but that of this browser. */
export async function endOtherSessions(): Promise<void> {
  await apiClient.delete('/auth/me/sessions')
}

/** Attempts to sign in to your account, newest first. */
export async function listSignIns(page: number, size: number): Promise<Page<SignInRecord>> {
  const { data } = await apiClient.get<Page<SignInRecord>>('/auth/me/sign-ins', { params: { page, size } })
  return data
}
