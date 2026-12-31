/**
 * DEMO MODE ONLY. Replaces the HTTP transport with in-browser sample responses so the
 * UI can be reviewed without the backend. Loaded only by `npm run dev:demo`
 * (see main.tsx) and excluded from production builds. The real APIs exist now, so it can go once approved.
 *
 * State (users, the signed-in session) lives in memory: a reload signs you out.
 */
import { AxiosError, AxiosHeaders, type AxiosInstance, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import type { ApiErrorBody, CreateUserRequest, LoginRequest, LoginResponse, Page, UpdateUserRequest, User } from '../api/types'
import { buildDemoDashboard, DEMO_PASSWORD, DEMO_USERS } from './demoFixtures'

const LATENCY_MS = 350
const TOKEN_PREFIX = 'demo-token-'

const users: User[] = DEMO_USERS.map((u) => ({ ...u }))
const passwords = new Map<number, string>(users.map((u) => [u.id, DEMO_PASSWORD]))
/** Stands in for the HttpOnly refresh cookie. */
let sessionUserId: number | null = null

function respond<T>(config: InternalAxiosRequestConfig, status: number, data: T): AxiosResponse<T> {
  return { data, status, statusText: String(status), headers: new AxiosHeaders(), config }
}

function fail(config: InternalAxiosRequestConfig, status: number, error: string, message: string): never {
  const body: ApiErrorBody = { timestamp: new Date().toISOString(), status, error, message, path: `/api${config.url ?? ''}` }
  throw new AxiosError(message, String(status), config, null, respond(config, status, body))
}

function body<T>(config: InternalAxiosRequestConfig): T {
  return (typeof config.data === 'string' ? JSON.parse(config.data) : config.data) as T
}

function currentUser(config: InternalAxiosRequestConfig): User {
  const header = AxiosHeaders.from(config.headers).get('Authorization')
  const token = typeof header === 'string' ? header.replace(/^Bearer /, '') : ''
  const id = token.startsWith(TOKEN_PREFIX) ? Number(token.slice(TOKEN_PREFIX.length)) : NaN
  return users.find((u) => u.id === id && u.active) ?? fail(config, 401, 'UNAUTHORIZED', 'Authentication is required. Please sign in.')
}

function requireAdmin(config: InternalAxiosRequestConfig): User {
  const user = currentUser(config)
  if (user.role !== 'ADMIN') fail(config, 403, 'FORBIDDEN', 'You do not have permission to do that.')
  return user
}

function session(config: InternalAxiosRequestConfig, user: User): AxiosResponse<LoginResponse> {
  sessionUserId = user.id
  return respond(config, 200, { accessToken: `${TOKEN_PREFIX}${user.id}`, tokenType: 'Bearer', expiresIn: 900, user })
}

function listUsers(config: InternalAxiosRequestConfig): Page<User> {
  const params = (config.params ?? {}) as Record<string, string | number | boolean | undefined>
  const q = String(params.q ?? '').toLowerCase()
  const page = Number(params.page ?? 0)
  const size = Number(params.size ?? 20)
  const [field, dir] = String(params.sort ?? 'fullName,asc').split(',') as [keyof User, string]
  const filtered = users
    .filter((u) => !q || u.fullName.toLowerCase().includes(q) || u.email.includes(q) || (u.jobTitle ?? '').toLowerCase().includes(q))
    .filter((u) => params.role === undefined || u.role === params.role)
    .filter((u) => params.active === undefined || u.active === params.active)
    .sort((a, b) => String(a[field]).localeCompare(String(b[field])) * (dir === 'desc' ? -1 : 1))
  return {
    content: filtered.slice(page * size, page * size + size),
    page,
    size,
    totalElements: filtered.length,
    totalPages: Math.ceil(filtered.length / size),
  }
}

async function handle(config: InternalAxiosRequestConfig): Promise<AxiosResponse> {
  await new Promise((resolve) => setTimeout(resolve, LATENCY_MS))
  const method = (config.method ?? 'get').toUpperCase()
  const url = config.url ?? ''

  if (method === 'POST' && url === '/auth/login') {
    const { email, password } = body<LoginRequest>(config)
    const user = users.find((u) => u.email === email?.toLowerCase())
    if (!user || !user.active || passwords.get(user.id) !== password) fail(config, 401, 'UNAUTHORIZED', 'Invalid email or password.')
    return session(config, user)
  }
  if (method === 'POST' && url === '/auth/refresh') {
    const user = users.find((u) => u.id === sessionUserId && u.active)
    if (!user) fail(config, 401, 'UNAUTHORIZED', 'Your session has expired. Please sign in again.')
    return session(config, user)
  }
  if (method === 'POST' && url === '/auth/logout') {
    sessionUserId = null
    return respond(config, 204, null)
  }
  if (method === 'GET' && url === '/auth/me') return respond(config, 200, currentUser(config))

  if (method === 'GET' && url === '/dashboard/summary') {
    currentUser(config)
    return respond(config, 200, buildDemoDashboard())
  }

  if (url === '/users' && method === 'GET') {
    requireAdmin(config)
    return respond(config, 200, listUsers(config))
  }
  if (url === '/users' && method === 'POST') {
    requireAdmin(config)
    const request = body<CreateUserRequest>(config)
    const email = request.email.trim().toLowerCase()
    if (users.some((u) => u.email === email)) fail(config, 409, 'CONFLICT', 'A user with this email already exists.')
    const now = new Date().toISOString()
    const user: User = {
      id: Math.max(...users.map((u) => u.id)) + 1,
      fullName: request.fullName.trim(),
      email,
      role: request.role,
      jobTitle: request.jobTitle?.trim() || null,
      active: true,
      twoFactorEnabled: false,
      createdAt: now,
      updatedAt: now,
    }
    users.push(user)
    passwords.set(user.id, request.password)
    return respond(config, 201, user)
  }

  const userPath = /^\/users\/(\d+)(\/password)?$/.exec(url)
  if (userPath) {
    const actor = requireAdmin(config)
    const user = users.find((u) => u.id === Number(userPath[1])) ?? fail(config, 404, 'NOT_FOUND', 'User was not found.')
    if (userPath[2] && method === 'POST') {
      passwords.set(user.id, body<{ password: string }>(config).password)
      return respond(config, 204, null)
    }
    if (method === 'PATCH') {
      const changes = body<UpdateUserRequest>(config)
      if (actor.id === user.id && changes.role && changes.role !== user.role)
        fail(config, 400, 'BAD_REQUEST', 'You cannot change your own role.')
      if (actor.id === user.id && changes.active === false) fail(config, 400, 'BAD_REQUEST', 'You cannot deactivate your own account.')
      Object.assign(user, {
        ...(changes.fullName !== undefined && { fullName: changes.fullName.trim() }),
        ...(changes.role !== undefined && { role: changes.role }),
        ...(changes.active !== undefined && { active: changes.active }),
        ...(changes.jobTitle !== undefined && { jobTitle: changes.jobTitle.trim() || null }),
        updatedAt: new Date().toISOString(),
      })
      return respond(config, 200, user)
    }
  }

  return fail(config, 501, 'NOT_IMPLEMENTED', `${method} /api${url} is not available in demo mode.`)
}

export function installDemoAdapter(client: AxiosInstance) {
  client.defaults.adapter = handle
  console.info('[TaskFlow] Demo mode: API calls are served by src/dev/demoAdapter.ts')
}
