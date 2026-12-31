import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../features/auth/tokenStore'
import { ApiError, apiClient, setSessionHandlers, toApiError } from './client'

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

describe('automatic session refresh', () => {
  type Handler = (config: InternalAxiosRequestConfig) => { status: number; data?: unknown }
  const originalAdapter = apiClient.defaults.adapter
  let calls: Array<{ url: string; auth: string | null }>

  function useServer(handler: Handler) {
    calls = []
    apiClient.defaults.adapter = async (cfg) => {
      const auth = AxiosHeaders.from(cfg.headers).get('Authorization')
      calls.push({ url: cfg.url ?? '', auth: typeof auth === 'string' ? auth : null })
      const { status, data } = handler(cfg)
      const response = { status, statusText: '', headers: {}, config: cfg, data }
      if (status >= 400) throw new AxiosError('fail', String(status), cfg, null, response)
      return response
    }
  }

  const unauthorized = { status: 401, data: { error: 'UNAUTHORIZED', message: 'Authentication is required.' } }
  const session = (token: string) => ({
    status: 200,
    data: { accessToken: token, tokenType: 'Bearer', expiresIn: 900, user: { id: 1, fullName: 'A', email: 'a@x', role: 'ADMIN' } },
  })

  const handlers = { onRefreshed: vi.fn(), onExpired: vi.fn() }

  beforeEach(() => {
    vi.clearAllMocks()
    tokenStore.set('expired-token')
    setSessionHandlers(handlers)
  })

  afterEach(() => {
    apiClient.defaults.adapter = originalAdapter
    setSessionHandlers(null)
    tokenStore.set(null)
  })

  it('refreshes once and retries the request with the new token', async () => {
    useServer((cfg) => {
      if (cfg.url === '/auth/refresh') return session('fresh-token')
      const auth = AxiosHeaders.from(cfg.headers).get('Authorization')
      return auth === 'Bearer fresh-token' ? { status: 200, data: 'ok' } : unauthorized
    })

    const response = await apiClient.get('/projects')

    expect(response.data).toBe('ok')
    expect(calls.map((c) => c.url)).toEqual(['/projects', '/auth/refresh', '/projects'])
    // The server refuses every request with an expired token, also the one for a new token.
    expect(calls[1].auth).toBeFalsy()
    expect(calls[2].auth).toBe('Bearer fresh-token')
    expect(tokenStore.get()).toBe('fresh-token')
    expect(handlers.onRefreshed).toHaveBeenCalledOnce()
    expect(handlers.onExpired).not.toHaveBeenCalled()
  })

  it('shares one refresh between parallel requests', async () => {
    useServer((cfg) => {
      if (cfg.url === '/auth/refresh') return session('fresh-token')
      const auth = AxiosHeaders.from(cfg.headers).get('Authorization')
      return auth === 'Bearer fresh-token' ? { status: 200, data: cfg.url } : unauthorized
    })

    const results = await Promise.all([apiClient.get('/a'), apiClient.get('/b'), apiClient.get('/c')])

    expect(results.map((r) => r.data)).toEqual(['/a', '/b', '/c'])
    expect(calls.filter((c) => c.url === '/auth/refresh')).toHaveLength(1)
  })

  it('ends the session when the refresh is rejected', async () => {
    useServer(() => unauthorized)

    await expect(apiClient.get('/projects')).rejects.toMatchObject({ status: 401 })

    expect(calls.map((c) => c.url)).toEqual(['/projects', '/auth/refresh'])
    expect(handlers.onExpired).toHaveBeenCalledOnce()
  })

  it.each([
    ['the sign-in service is down', 503, 'SERVICE_UNAVAILABLE'],
    ['the sign-in service does not answer in time', 504, 'GATEWAY_TIMEOUT'],
    ['too many requests were made', 429, 'TOO_MANY_REQUESTS'],
  ])('keeps the session when it cannot be renewed because %s', async (_reason, status, code) => {
    let renewable = false
    useServer((cfg) => {
      if (cfg.url === '/auth/refresh') return renewable ? session('fresh-token') : { status, data: { error: code, message: 'Try again shortly.' } }
      const auth = AxiosHeaders.from(cfg.headers).get('Authorization')
      return auth === 'Bearer fresh-token' ? { status: 200, data: 'ok' } : unauthorized
    })

    // The user sees why it failed, not "Authentication is required".
    await expect(apiClient.get('/projects')).rejects.toMatchObject({ status, code, message: 'Try again shortly.' })
    expect(handlers.onExpired).not.toHaveBeenCalled()

    renewable = true
    await expect(apiClient.get('/projects')).resolves.toMatchObject({ data: 'ok' })
    expect(handlers.onExpired).not.toHaveBeenCalled()
  })

  it('keeps the session when the refresh cannot reach the server', async () => {
    useServer((cfg) => {
      if (cfg.url === '/auth/refresh') throw new AxiosError('Network Error', AxiosError.ERR_NETWORK, cfg)
      return unauthorized
    })

    await expect(apiClient.get('/projects')).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' })

    expect(handlers.onExpired).not.toHaveBeenCalled()
  })

  it('ends the session when even the retried request is unauthorized', async () => {
    useServer((cfg) => (cfg.url === '/auth/refresh' ? session('fresh-token') : unauthorized))

    await expect(apiClient.get('/projects')).rejects.toMatchObject({ status: 401 })

    expect(calls.map((c) => c.url)).toEqual(['/projects', '/auth/refresh', '/projects'])
    expect(handlers.onExpired).toHaveBeenCalledOnce()
  })

  it.each([
    '/auth/login',
    '/auth/login/code',
    '/auth/login/code/resend',
    '/auth/logout',
    '/auth/password/forgot',
    '/auth/password/reset',
  ])('sends no token to %s and never refreshes for it', async (url) => {
    useServer(() => unauthorized)

    await expect(apiClient.post(url)).rejects.toMatchObject({ status: 401 })

    expect(calls.map((c) => c.url)).toEqual([url])
    expect(calls[0].auth).toBeFalsy()
    expect(handlers.onExpired).not.toHaveBeenCalled()
  })

  it('does not refresh for other errors such as 403', async () => {
    useServer(() => ({ status: 403, data: { error: 'FORBIDDEN', message: 'No.' } }))

    await expect(apiClient.get('/users')).rejects.toMatchObject({ status: 403 })

    expect(calls).toHaveLength(1)
  })

  it('keeps the server message of a failed file download', async () => {
    const body = { error: 'BAD_REQUEST', message: 'More than 10000 tasks match.' }
    useServer(() => ({ status: 400, data: new Blob([JSON.stringify(body)], { type: 'application/json' }) }))

    await expect(apiClient.get('/reports/tasks.csv', { responseType: 'blob' })).rejects.toMatchObject({
      status: 400,
      code: 'BAD_REQUEST',
      message: 'More than 10000 tasks match.',
    })
  })

  it('uses the generic message when a failed download has no JSON body', async () => {
    useServer(() => ({ status: 500, data: new Blob(['<html>oops</html>'], { type: 'text/html' }) }))

    await expect(apiClient.get('/reports/tasks.csv', { responseType: 'blob' })).rejects.toMatchObject({
      status: 500,
      message: 'The server encountered an error. Please try again later.',
    })
  })
})
