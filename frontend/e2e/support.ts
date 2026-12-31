import { randomBytes } from 'node:crypto'
import { expect, type APIRequestContext, type Locator, type Page } from '@playwright/test'

export interface Account {
  fullName: string
  email: string
  password: string
}

export function fromEnvironment(name: string): string {
  const value = process.env[name]
  if (!value) throw new Error(`${name} is not set. Run infrastructure/scripts/run-e2e.ps1.`)
  return value
}

/** The first administrator, created by auth-service on its first start (BOOTSTRAP_ADMIN_*). */
export const ADMIN: Account = {
  fullName: 'Administrator',
  email: fromEnvironment('E2E_ADMIN_EMAIL'),
  password: fromEnvironment('E2E_ADMIN_PASSWORD'),
}

/** An account the tests create, with a password that exists only during this run. */
export function newAccount(fullName: string, email: string): Account {
  return { fullName, email, password: `E2e-${randomBytes(12).toString('hex')}` }
}

export async function submitLogin(page: Page, email: string, password: string) {
  await page.getByLabel('Email').fill(email)
  await page.getByRole('textbox', { name: 'Password' }).fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
}

export async function signIn(page: Page, account: Account) {
  await page.goto('/login')
  await submitLogin(page, account.email, account.password)
  await expect(page.getByText(`Welcome back, ${account.fullName.split(' ')[0]}!`)).toBeVisible()
}

export function dialog(page: Page, title: string): Locator {
  return page.getByRole('dialog', { name: title })
}

/** The green message shown after a successful action. */
export async function expectNotice(page: Page, text: string) {
  await expect(page.getByRole('status').filter({ hasText: text })).toBeVisible()
}

/** The bell in the header. Its label carries the unread count; the count is fetched when the page loads. */
export async function expectUnread(page: Page, count: number) {
  const name = count === 0 ? 'Notifications' : `Notifications, ${count} unread`
  // Services deliver notifications just after the change itself, so look again until it has arrived.
  await expect(async () => {
    await page.reload()
    await expect(page.getByRole('banner').getByRole('link', { name, exact: true })).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 30_000 })
}

/** Collects script errors, console errors and refused requests of the page from now on. */
export function watchForProblems(page: Page): string[] {
  const problems: string[] = []
  page.on('pageerror', (error) => problems.push(error.message))
  page.on('console', (message) => {
    if (message.type() === 'error') problems.push(message.text())
  })
  page.on('response', (response) => {
    if (response.status() >= 400) problems.push(`${response.status()} ${response.url()}`)
  })
  return problems
}

export interface ApiAnswer {
  status: number
  text: string
}

export type ApiCall = (method: string, path: string, data?: unknown) => Promise<ApiAnswer>

/** Calls the API directly, the way someone would who bypasses the web app, with the account's own valid token. */
export async function apiAs(request: APIRequestContext, account: Account): Promise<ApiCall> {
  const login = await request.post('/api/auth/login', { data: { email: account.email, password: account.password } })
  expect(login.status()).toBe(200)
  const { accessToken } = (await login.json()) as { accessToken: string }
  return apiWithToken(request, accessToken)
}

export function apiWithToken(request: APIRequestContext, token: string | null): ApiCall {
  return async (method, path, data) => {
    const response = await request.fetch(path, {
      method,
      data,
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    })
    return { status: response.status(), text: await response.text() }
  }
}

/** A date input's value for `days` from today, in local time. */
export function dateFromToday(days: number): string {
  const date = new Date()
  date.setDate(date.getDate() + days)
  const two = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}`
}

/** The number at the end of a page address such as /projects/7. */
export function idInUrl(page: Page): number {
  const id = Number(new URL(page.url()).pathname.split('/').at(-1))
  expect(id).toBeGreaterThan(0)
  return id
}
