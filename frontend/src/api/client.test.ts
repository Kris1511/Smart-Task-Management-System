import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import { describe, expect, it } from 'vitest'
import { ApiError, toApiError } from './client'

const config = { headers: new AxiosHeaders() } as InternalAxiosRequestConfig

function httpError(status: number, data: unknown) {
  return new AxiosError('fail', 'ERR', config, null, {
    status,
    statusText: '',
    headers: {},
    config,
    data,
  })
}

describe('toApiError', () => {
  it('uses the standard backend error body', () => {
    const error = toApiError(
      httpError(400, {
        status: 400,
        error: 'VALIDATION_FAILED',
        message: 'Request is invalid.',
        path: '/api/tasks',
        timestamp: '2026-12-17T00:00:00Z',
        fieldErrors: [{ field: 'title', message: 'must not be blank' }],
      }),
    )
    expect(error).toBeInstanceOf(ApiError)
    expect(error.status).toBe(400)
    expect(error.code).toBe('VALIDATION_FAILED')
    expect(error.message).toBe('Request is invalid.')
    expect(error.fieldErrors).toEqual({ title: 'must not be blank' })
  })

  it('falls back to a readable message when the body is missing', () => {
    const error = toApiError(httpError(403, undefined))
    expect(error.status).toBe(403)
    expect(error.message).toBe('You do not have permission to do that.')
  })

  it('reports network failures with status 0', () => {
    const error = toApiError(new AxiosError('Network Error', AxiosError.ERR_NETWORK, config))
    expect(error.status).toBe(0)
    expect(error.code).toBe('NETWORK_ERROR')
  })

  it('reports timeouts', () => {
    const error = toApiError(new AxiosError('timeout', AxiosError.ECONNABORTED, config))
    expect(error.code).toBe('TIMEOUT')
  })

  it('wraps unknown errors', () => {
    expect(toApiError(new Error('boom')).code).toBe('UNKNOWN')
  })
})
