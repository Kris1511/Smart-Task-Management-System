import { expect, test, type APIRequestContext, type Browser, type Page } from '@playwright/test'
import { ADMIN, apiAs, fromEnvironment, newAccount, signIn, submitLogin, watchForProblems, type Account, type ApiCall } from './support.ts'

/*
 * Running TaskFlow: emails, the audit log, the system status and the limits on requests, through the web app, the gateway,
 * all services and a real mail server (a mailbox that keeps every email). Has accounts and a project of its own.
 *
 * The last test uses up the sign-ins of this address for a minute, so nothing that signs in may follow it.
 */
test.describe.configure({ mode: 'serial' })

const MAILBOX = fromEnvironment('E2E_MAILBOX_URL')

const LEAD = newAccount('Greta Mover', 'greta@e2e.test')
const WORKER = newAccount('Theo Packer', 'packer@e2e.test')

const PROJECT = 'Moving house'
const PACK = 'Pack the kitchen'
const VAN = 'Rent a van'
const SECOND_PROJECT = 'Garden party'

let mail: APIRequestContext
let admin: Page
let worker: Page
let lead: ApiCall
let workerId: number
let projectId: number
let pack: number

test.beforeAll(async ({ browser, playwright }) => {
  mail = await playwright.request.newContext()
  const api = (await browser.newContext()).request
  const asAdmin = await apiAs(api, ADMIN)
  await create(asAdmin, '/api/users', { ...LEAD, role: 'PROJECT_MANAGER' })
  workerId = await create(asAdmin, '/api/users', { ...WORKER, role: 'EMPLOYEE' })
  lead = await apiAs(api, LEAD)
  projectId = await create(lead, '/api/projects', { name: PROJECT })
  await addWorker(projectId)
  pack = await create(lead, '/api/tasks', { projectId, title: PACK, assigneeUserId: workerId, priority: 'HIGH' })
  admin = await open(browser, ADMIN)
})

test.afterAll(async () => {
  await Promise.all([admin?.context().close(), worker?.context().close(), mail?.dispose()])
})

test('an invitation and an assignment arrive by email, with links that lead there', async ({ browser }) => {
  const text = await emailsTo(WORKER, PROJECT, PACK)
  expect(text).toContain('Hello Theo Packer,')
  expect(text).toContain('Greta Mover')
  const links = text.match(/https?:\/\/\S+/g) ?? []
  const base = process.env.E2E_BASE_URL
  expect(links).toEqual(expect.arrayContaining([`${base}/projects/${projectId}`, `${base}/tasks/${pack}`, `${base}/settings`]))

  // Following the link before signing in leads to the task after signing in.
  worker = await (await browser.newContext()).newPage()
  await worker.goto(links.find((link) => link.endsWith(`/tasks/${pack}`))!)
  await submitLogin(worker, WORKER.email, WORKER.password)
  await expect(worker.getByRole('heading', { level: 1, name: PACK })).toBeVisible()
})

test('nobody gets emails that they have switched off', async () => {
  await worker.goto('/settings')
  await worker.getByRole('checkbox', { name: 'Email: Assigned to a task' }).click() // changes once it is saved
  await expect(worker.getByText('Saved.')).toBeVisible()
  await worker.reload()
  await expect(worker.getByRole('checkbox', { name: 'Email: Assigned to a task' })).not.toBeChecked()
  await expect(worker.getByRole('checkbox', { name: /^Assigned to a task/ })).toBeChecked()

  await create(lead, '/api/tasks', { projectId, title: VAN, assigneeUserId: workerId })
  // The task is announced in the app …
  await worker.goto('/notifications')
  await expect(async () => {
    await worker.reload()
    await expect(worker.getByRole('main').getByText(VAN).first()).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 30_000 })
  // … and a later email of another kind arrives without it.
  await addWorker(await create(lead, '/api/projects', { name: SECOND_PROJECT }))
  expect(await emailsTo(WORKER, SECOND_PROJECT)).not.toContain(VAN)
})

test('the audit log shows who did what', async () => {
  expect((await lead('PATCH', `/api/tasks/${pack}/status`, { status: 'IN_PROGRESS' })).status).toBe(200)
  await admin.goto('/')
  await admin.getByRole('link', { name: 'Audit Log' }).click()
  await expect(admin.getByRole('heading', { level: 1, name: 'Audit log' })).toBeVisible()

  const filters = admin.getByRole('group', { name: 'Filters' })
  await filters.getByLabel('Person').selectOption({ label: LEAD.fullName })
  await filters.getByLabel('About').selectOption({ label: 'Tasks' })
  const entries = admin.getByRole('table', { name: 'Audit log' }).getByRole('row')
  // Entries travel to the log in the background, so look again until the newest one has arrived.
  await expect(async () => {
    await admin.reload()
    await expect(entries.nth(1)).toContainText('Status changed', { timeout: 3_000 })
  }).toPass({ timeout: 30_000 })
  await expect(entries).toHaveCount(4) // the heading, two new tasks and the new status
  await expect(entries.nth(1)).toContainText(LEAD.fullName)
  await expect(entries.nth(1)).toContainText('To do → In progress')
  await expect(entries.nth(2)).toContainText('Task created')
  await expect(entries.nth(2)).toContainText(VAN)

  await filters.getByLabel('Action').selectOption({ label: 'Member added' })
  await expect(admin.getByText('No entries match these filters')).toBeVisible()
  await filters.getByLabel('About').selectOption({ label: 'Projects' })
  await expect(entries).toHaveCount(3)
  await expect(entries.nth(2).getByRole('link', { name: PROJECT })).toHaveAttribute('href', `/projects/${projectId}`)
  await expect(entries.nth(2)).toContainText(WORKER.fullName)

  // The filters are part of the address, and a past day has no entries.
  await filters.getByLabel('To', { exact: true }).fill('2020-01-01')
  await expect(admin).toHaveURL(/to=2020-01-01/)
  await expect(admin.getByText('No entries match these filters')).toBeVisible()
  await admin.getByRole('button', { name: 'Clear filters' }).click()
  await expect(admin).toHaveURL(/\/admin\/audit$/)
  await expect(entries.nth(1)).toBeVisible()
})

test('a failed sign-in is recorded without what was typed', async ({ request }) => {
  const typed = { email: 'my-secret-by-mistake@e2e.test', password: 'typed-by-mistake' }
  expect((await request.post('/api/auth/login', { data: typed })).status()).toBe(401)

  await admin.goto('/admin/audit?action=SIGN_IN_FAILED')
  const newest = admin.getByRole('table', { name: 'Audit log' }).getByRole('row').nth(1)
  await expect(async () => {
    await admin.reload()
    await expect(newest).toContainText('An address without an account', { timeout: 3_000 })
  }).toPass({ timeout: 30_000 })
  await expect(newest).toContainText('Unknown')
  const log = await (await apiAs(request, ADMIN))('GET', '/api/audit?size=100')
  expect(log.status).toBe(200)
  expect(log.text).not.toContain('by-mistake')
})

test('the audit log and the system status are for administrators only', async ({ request }) => {
  await worker.goto('/')
  await expect(worker.getByRole('link', { name: 'Tasks', exact: true }).first()).toBeVisible()
  await expect(worker.getByRole('link', { name: 'Audit Log' })).toHaveCount(0)
  await expect(worker.getByRole('link', { name: 'System Status' })).toHaveCount(0)
  for (const path of ['/admin/audit', '/admin/system']) {
    await worker.goto(path)
    await expect(worker.getByText("You don't have access to this page")).toBeVisible()
  }
  const asWorker = await apiAs(request, WORKER)
  for (const call of [lead, asWorker]) {
    expect((await call('GET', '/api/audit')).status).toBe(403)
    expect((await call('GET', '/api/system/status')).status).toBe(403)
  }
  // Nobody can change the log, not even an administrator.
  const asAdmin = await apiAs(request, ADMIN)
  const { content } = JSON.parse((await asAdmin('GET', '/api/audit?size=1')).text) as { content: { id: number }[] }
  for (const [method, path] of [['DELETE', `/api/audit/${content[0].id}`], ['PUT', `/api/audit/${content[0].id}`], ['POST', '/api/audit']]) {
    expect((await asAdmin(method, path, method === 'DELETE' ? undefined : {})).status, `${method} ${path}`).toBeGreaterThanOrEqual(400)
  }
  // What services tell each other cannot be reached from outside.
  expect((await asAdmin('GET', '/internal/status')).text).not.toContain('"jobs"')
})

test('the system status shows every service at work', async () => {
  await admin.goto('/admin/system')
  await expect(admin.getByRole('heading', { level: 1, name: 'System status' })).toBeVisible()
  const overview = admin.getByRole('list', { name: 'Overview' })
  await expect(overview.getByRole('listitem').filter({ hasText: 'Services running' })).toContainText('4 of 4')
  await expect(overview.getByRole('listitem').filter({ hasText: 'Notifications to email' })).toContainText(/Last 24 hours: [1-9]\d* sent, 0 failed/)
  for (const name of ['Accounts and sign-in', 'Projects', 'Tasks and figures', 'Notifications and audit log']) {
    const card = admin.getByRole('region', { name })
    await expect(card.getByText('Running', { exact: true })).toBeVisible()
    await expect(card.getByText(/^Answers in \d+ ms$/)).toHaveCount(2) // MySQL and Redis
  }
  await expect(admin.getByRole('region', { name: 'Tasks and figures' }).getByText('Creating recurring tasks')).toBeVisible()
  await expect(admin.getByRole('region', { name: 'Notifications and audit log' }).getByText('Sending emails')).toBeVisible()

  const before = await admin.getByText(/^Checked /).textContent()
  expect(before).toBeTruthy()
  await admin.getByRole('button', { name: 'Check now' }).click()
  await expect(admin.getByRole('button', { name: 'Check now' })).toBeEnabled()
  await expect(admin.getByRole('alert')).toHaveCount(0)
})

test('the new screens work without errors, on a phone too', async () => {
  await admin.goto('/')
  const problems = watchForProblems(admin)
  for (const size of [{ width: 1280, height: 800 }, { width: 375, height: 740 }]) {
    await admin.setViewportSize(size)
    for (const [path, heading] of [['/admin/audit', 'Audit log'], ['/admin/system', 'System status'], ['/settings', 'Settings']]) {
      await admin.goto(path)
      await expect(admin.getByRole('heading', { level: 1, name: heading })).toBeVisible()
      await expect(admin.getByText(/^(Loading|Asking) .*…$/)).toHaveCount(0)
      const tooWide = await admin.locator('html').evaluate((html) => html.scrollWidth - html.clientWidth)
      expect(tooWide, `${path} at ${size.width}`).toBeLessThanOrEqual(0)
    }
  }
  expect(problems).toEqual([])
})

test('too many sign-ins from one address have to wait', async ({ page, request }) => {
  // With the right password, because wrong ones have a stricter limit of their own.
  const data = { email: LEAD.email, password: LEAD.password }
  const answers = await Promise.all(Array.from({ length: 40 }, () => request.post('/api/auth/login', { data })))
  expect([...new Set(answers.map((answer) => answer.status()))].sort()).toEqual([200, 429])
  const refused = answers.find((answer) => answer.status() === 429)!
  expect(Number(refused.headers()['retry-after'])).toBeGreaterThan(0)
  expect(await refused.json()).toMatchObject({ status: 429, error: 'TOO_MANY_REQUESTS' })

  await page.goto('/login')
  await submitLogin(page, ADMIN.email, ADMIN.password)
  await expect(page.getByRole('alert')).toContainText(/^Too many requests\. Please try again in/)
  // Whoever is signed in is not affected.
  expect((await lead('GET', '/api/projects')).status).toBe(200)
})

async function open(browser: Browser, account: Account): Promise<Page> {
  const page = await (await browser.newContext()).newPage()
  await signIn(page, account)
  return page
}

async function create(call: ApiCall, path: string, data: unknown): Promise<number> {
  const { status, text } = await call('POST', path, data)
  expect(status, `${path}: ${text}`).toBe(201)
  return (JSON.parse(text) as { id: number }).id
}

async function addWorker(toProject: number) {
  const added = await lead('POST', `/api/projects/${toProject}/members`, { userId: workerId, projectRole: 'MEMBER' })
  expect(added.status, added.text).toBe(201)
}

/** The text of all emails to someone, once every one of `mentions` has arrived. News close together share one email. */
async function emailsTo(account: Account, ...mentions: string[]): Promise<string> {
  let text = ''
  await expect(async () => {
    const found = await mail.get(`${MAILBOX}/api/v1/search`, { params: { query: `to:${account.email}` } })
    const { messages } = (await found.json()) as { messages: { ID: string }[] }
    const bodies = await Promise.all(
      messages.map(async ({ ID }) => ((await (await mail.get(`${MAILBOX}/api/v1/message/${ID}`)).json()) as { Text: string }).Text),
    )
    text = bodies.join('\n')
    for (const mention of mentions) expect(text).toContain(mention)
  }).toPass({ timeout: 60_000 })
  return text
}
