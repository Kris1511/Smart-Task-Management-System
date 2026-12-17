import axios, { AxiosError } from 'axios'
import { API_BASE_URL } from '../config/app'
import { tokenStore } from '../features/auth/tokenStore'
import type { ApiErrorBody } from './types'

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

apiClient.interceptors.request.use((config) => {
  const token = tokenStore.get()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

type UnauthorizedListener = () => void
let onUnauthorized: UnauthorizedListener | null = null

/** Registered by AuthProvider so an expired/invalid token ends the session. */
export function setUnauthorizedHandler(listener: UnauthorizedListener | null) {
  onUnauthorized = listener
}

apiClient.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const apiError = toApiError(error)
    const isLoginCall = error instanceof AxiosError && error.config?.url?.endsWith('/auth/login')
    if (apiError.status === 401 && !isLoginCall) {
      onUnauthorized?.()
    }
    return Promise.reject(apiError)
  },
)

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
    default:
      return status >= 500 ? 'The server encountered an error. Please try again later.' : 'Request failed.'
  }
}
