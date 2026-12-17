/**
 * DEMO MODE ONLY. Replaces the HTTP transport with in-browser sample responses so the
 * UI can be reviewed before the backend exists. Loaded only by `npm run dev:demo`
 * (see main.tsx) and excluded from production builds. Delete in Phase 6.
 */
import { AxiosError, AxiosHeaders, type AxiosInstance, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import type { ApiErrorBody, LoginRequest, LoginResponse } from '../api/types'
import { buildDemoDashboard, DEMO_PASSWORD, DEMO_USERS } from './demoFixtures'

const LATENCY_MS = 350
const TOKEN_PREFIX = 'demo-token-'

function respond<T>(config: InternalAxiosRequestConfig, status: number, data: T): AxiosResponse<T> {
  return { data, status, statusText: String(status), headers: new AxiosHeaders(), config }
}

function fail(config: InternalAxiosRequestConfig, status: number, error: string, message: string): never {
  const body: ApiErrorBody = { timestamp: new Date().toISOString(), status, error, message, path: `/api${config.url ?? ''}` }
  throw new AxiosError(message, String(status), config, null, respond(config, status, body))
}

function currentUser(config: InternalAxiosRequestConfig) {
  const header = AxiosHeaders.from(config.headers).get('Authorization')
  const token = typeof header === 'string' ? header.replace(/^Bearer /, '') : ''
  const id = token.startsWith(TOKEN_PREFIX) ? Number(token.slice(TOKEN_PREFIX.length)) : NaN
  return DEMO_USERS.find((u) => u.id === id) ?? fail(config, 401, 'UNAUTHORIZED', 'Authentication required.')
}

async function handle(config: InternalAxiosRequestConfig): Promise<AxiosResponse> {
  await new Promise((resolve) => setTimeout(resolve, LATENCY_MS))
  const method = (config.method ?? 'get').toUpperCase()
  const url = config.url ?? ''

  if (method === 'POST' && url === '/auth/login') {
    const body = (typeof config.data === 'string' ? JSON.parse(config.data) : config.data) as LoginRequest
    const user = DEMO_USERS.find((u) => u.email === body.email?.toLowerCase())
    if (!user || body.password !== DEMO_PASSWORD) fail(config, 401, 'UNAUTHORIZED', 'Invalid email or password.')
    const response: LoginResponse = { accessToken: `${TOKEN_PREFIX}${user.id}`, tokenType: 'Bearer', expiresIn: 900, user }
    return respond(config, 200, response)
  }

  if (method === 'GET' && url === '/auth/me') return respond(config, 200, currentUser(config))

  if (method === 'GET' && url === '/dashboard/summary') {
    currentUser(config)
    return respond(config, 200, buildDemoDashboard())
  }

  return fail(config, 501, 'NOT_IMPLEMENTED', `${method} /api${url} is not available in demo mode.`)
}

export function installDemoAdapter(client: AxiosInstance) {
  client.defaults.adapter = handle
  console.info('[TaskFlow] Demo mode: API calls are served by src/dev/demoAdapter.ts')
}
