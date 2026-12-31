import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios'
import { API_BASE_URL } from '../config/app'
import { tokenStore } from '../features/auth/tokenStore'
import type { ApiErrorBody, LoginResponse } from './types'

/** Normalised error thrown by every API call. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: Record<string, string>

  constructor(status: number, code: string, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
  }
}

export const apiClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15_000,
  headers: { 'Content-Type': 'application/json' },
})

/**
 * Requests that work without an access token. It is not even sent along, because the server refuses every request with an
 * expired one. Their 401 means "wrong password" or "session over", never "token expired, refresh and retry".
 */
const WITHOUT_TOKEN = [
  '/auth/login',
  '/auth/login/code',
  '/auth/login/code/resend',
  '/auth/refresh',
  '/auth/logout',
  '/auth/password/forgot',
  '/auth/password/reset',
]

function worksWithoutToken(path = ''): boolean {
  return WITHOUT_TOKEN.some((p) => path.endsWith(p))
}

apiClient.interceptors.request.use((config) => {
  const token = tokenStore.get()
  if (token && !worksWithoutToken(config.url)) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

// ---------------------------------------------------------------------------
// Session refresh
//
// The access token lives in memory and expires after ~15 minutes. When a call
// fails with 401, the client asks POST /auth/refresh for a new one (the refresh
// token travels in an HttpOnly cookie the page cannot read) and retries the call
// once. Concurrent 401s share a single refresh request.
// ---------------------------------------------------------------------------

export interface SessionHandlers {
  /** A refresh succeeded; the provider stores the (possibly updated) user. */
  onRefreshed: (session: LoginResponse) => void
  /** The server refused to renew the session; the provider signs the user out locally. */
  onExpired: () => void
}

let sessionHandlers: SessionHandlers | null = null

/** Registered by AuthProvider. */
export function setSessionHandlers(handlers: SessionHandlers | null) {
  sessionHandlers = handlers
}

let refreshInFlight: Promise<LoginResponse> | null = null

/**
 * Exchanges the refresh cookie for a new access token. Calls made while a refresh
 * is running share it, so parallel requests (or React StrictMode) refresh only once.
 */
export function refreshSession(): Promise<LoginResponse> {
  refreshInFlight ??= apiClient
    .post<LoginResponse>('/auth/refresh', undefined, { withCredentials: true })
    .then(({ data }) => {
      tokenStore.set(data.accessToken)
      return data
    })
    .finally(() => {
      refreshInFlight = null
    })
  return refreshInFlight
}

/**
 * {@link refreshSession}, and the rest of the app hears of the result: the user's data or, if the server refused, that
 * the session is over.
 */
export async function renewSession(): Promise<LoginResponse> {
  let session: LoginResponse
  try {
    session = await refreshSession()
  } catch (error) {
    if (!isTemporaryFailure(error)) sessionHandlers?.onExpired()
    throw error
  }
  sessionHandlers?.onRefreshed(session)
  return session
}

/**
 * True when the server could not be reached or could not answer right now, as opposed to refusing the request.
 * A session that could not be renewed for such a reason may still be valid, so it must not be ended.
 */
export function isTemporaryFailure(error: unknown): error is ApiError {
  return error instanceof ApiError && (error.status === 0 || error.status === 429 || error.status >= 500)
}

type RetriableConfig = InternalAxiosRequestConfig & { _retried?: boolean }

apiClient.interceptors.response.use(
  (response) => response,
  async (error: unknown) => {
    await readBlobErrorBody(error)
    const apiError = toApiError(error)
    const config = error instanceof AxiosError ? (error.config as RetriableConfig | undefined) : undefined

    if (apiError.status !== 401 || !config || worksWithoutToken(config.url)) {
      throw apiError
    }
    if (config._retried) {
      // Even a fresh token was rejected: the session is no longer valid.
      sessionHandlers?.onExpired()
      throw apiError
    }

    let session: LoginResponse
    try {
      session = await renewSession()
    } catch (refreshError) {
      throw isTemporaryFailure(refreshError) ? refreshError : apiError
    }
    config._retried = true
    config.headers.set('Authorization', `Bearer ${session.accessToken}`)
    return apiClient.request(config)
  },
)

/**
 * File downloads ask for a Blob, so a failed one carries its JSON error body as a Blob too.
 * Parse it, so the user sees the server's message rather than a generic one.
 */
async function readBlobErrorBody(error: unknown): Promise<void> {
  const response = error instanceof AxiosError ? error.response : undefined
  if (!(response?.data instanceof Blob)) return
  try {
    response.data = JSON.parse(await response.data.text())
  } catch {
    // Not JSON: the generic message for the status is used.
    response.data = undefined
  }
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error

  if (error instanceof AxiosError) {
    const body = error.response?.data as Partial<ApiErrorBody> | undefined
    if (error.response) {
      const fieldErrors = Object.fromEntries((body?.fieldErrors ?? []).map((f) => [f.field, f.message]))
      return new ApiError(
        error.response.status,
        body?.error ?? 'HTTP_ERROR',
        body?.message ?? defaultMessage(error.response.status),
        fieldErrors,
      )
    }
    if (error.code === AxiosError.ECONNABORTED) {
      return new ApiError(0, 'TIMEOUT', 'The server took too long to respond. Please try again.')
    }
    return new ApiError(0, 'NETWORK_ERROR', 'Unable to reach the server. Check your connection and try again.')
  }

  return new ApiError(0, 'UNKNOWN', 'Something went wrong. Please try again.')
}

function defaultMessage(status: number): string {
  switch (status) {
    case 400:
      return 'The request was invalid.'
    case 401:
      return 'Your session has expired. Please sign in again.'
    case 403:
      return 'You do not have permission to do that.'
    case 404:
      return 'The requested item was not found.'
    case 409:
      return 'This change conflicts with the current data.'
    case 413:
      return 'The file is too large.'
    default:
      return status >= 500 ? 'The server encountered an error. Please try again later.' : 'Request failed.'
  }
}
