import { expect, test, type APIRequestContext, type Browser, type BrowserContextOptions, type Page } from '@playwright/test'
import {
  ADMIN,
  apiAs,
  apiWithToken,
  dialog,
  expectNotice,
  fromEnvironment,
  newAccount,
  signIn,
  submitLogin,
  watchForProblems,
  type ApiCall,
} from './support.ts'

/*
 * Running TaskFlow: two-factor sign-in, forgotten passwords, sessions and the history of sign-ins, through the web app, the
 * gateway, the services and a real mail server (a mailbox that keeps every email). Has accounts of its own.
 */
test.describe.configure({ mode: 'serial' })

const MAILBOX = fromEnvironment('E2E_MAILBOX_URL')
const OWNER = newAccount('Nora Keeper', 'nora@e2e.test')
const NEW_PASSWORD = newAccount('', '').password
const PHONE = 'Mozilla/5.0 (Android 14; Mobile; rv:140.0) Gecko/140.0 Firefox/140.0'
const SIGN_IN_CODE = 'Your code to sign in to TaskFlow'

let mail: APIRequestContext
let asAdmin: ApiCall
let ownerId: number
let home: Page
let phone: Page

test.beforeAll(async ({ browser, playwright }) => {
  mail = await playwright.request.newContext()
  asAdmin = await apiAs((await browser.newContext()).request, ADMIN)
  const created = await asAdmin('POST', '/api/users', { ...OWNER, role: 'EMPLOYEE' })
  expect(created.status, created.text).toBe(201)
  ownerId = (JSON.parse(created.text) as { id: number }).id
  home = await newPage(browser)
  await signIn(home, OWNER)
})

test.afterAll(async () => {
  await Promise.all([home?.context().close(), phone?.context().close(), mail?.dispose()])
})

test('a session goes on when its access token has run out', async () => {
  // The server refuses the first token from now on, whatever it comes with.
  let first: string | undefined
  let refreshed = 0
  await home.route('**/api/**', async (route) => {
    const headers = { ...route.request().headers() }
    first ??= headers.authorization
    if (headers.authorization && headers.authorization === first) headers.authorization = 'Bearer no-longer-valid'
    if (route.request().url().endsWith('/api/auth/refresh')) refreshed++
    await route.continue({ headers })
  })
  await home.getByRole('link', { name: 'Projects', exact: true }).first().click()
  await expect(home.getByRole('heading', { level: 1, name: 'Projects' })).toBeVisible()
  await expect(home.getByText(/no projects/i).first()).toBeVisible()
  expect(first).toBeTruthy()
  expect(refreshed).toBe(1)
  await home.unroute('**/api/**')
})

test('two-factor sign-in is turned on with a code from an email', async () => {
  await home.goto('/profile')
  await home.getByRole('link', { name: 'Security', exact: true }).click()
  const card = home.getByRole('region', { name: 'Two-factor sign-in' })
  await expect(card.getByText('Off', { exact: true })).toBeVisible()
  await card.getByRole('button', { name: 'Turn on' }).click()
  await card.getByLabel('Code').fill(codeIn(await takeEmail(OWNER.email, 'Your code to turn on two-factor sign-in')))
  await card.getByRole('button', { name: 'Turn on' }).click()
  await expectNotice(home, 'Two-factor sign-in is on.')
  await expect(card.getByText('On', { exact: true })).toBeVisible()
})

test('the password alone does not sign in any more', async ({ browser, request }) => {
  const answer = await request.post('/api/auth/login', { data: { email: OWNER.email, password: OWNER.password } })
  expect(answer.status()).toBe(202)
  expect(Object.keys((await answer.json()) as object).sort()).toEqual(['challenge', 'expiresIn', 'resendIn', 'resendsLeft'])
  expect(answer.headers()['set-cookie']).toBeUndefined()
  await takeEmail(OWNER.email, SIGN_IN_CODE)

  phone = await newPage(browser, { userAgent: PHONE, viewport: { width: 375, height: 740 } })
  await phone.goto('/projects')
  await submitLogin(phone, OWNER.email, OWNER.password)
  await expect(phone.getByRole('heading', { name: 'Enter your code' })).toBeVisible()
  const code = codeIn(await takeEmail(OWNER.email, SIGN_IN_CODE))
  await enterCode(phone, code.slice(0, 5) + ((Number(code[5]) + 1) % 10))
  await expect(phone.getByText('This code is not right. Please check it and try again.')).toBeVisible()
  await enterCode(phone, code)
  // Goes on to the page that was asked for.
  await expect(phone.getByRole('heading', { level: 1, name: 'Projects' })).toBeVisible()
})

test('a session can be ended from another device, at once for every service', async ({ request }) => {
  const asPhone = apiWithToken(request, await tokenOf(phone))
  const paths = ['/api/auth/me', '/api/projects', '/api/tasks', '/api/notifications']
  for (const path of paths) expect((await asPhone('GET', path)).status, path).toBe(200)

  await home.goto('/profile/security')
  const sessions = home.getByRole('region', { name: 'Where you are signed in' })
  await expect(sessions.getByRole('listitem')).toHaveCount(2)
  await expect(sessions.getByRole('listitem').first()).toContainText('This browser')
  await sessions.getByRole('button', { name: 'Sign out Firefox on Android' }).click()
  await expectNotice(home, 'Firefox on Android was signed out.')
  await expect(sessions.getByRole('listitem')).toHaveCount(1)

  for (const path of paths) expect((await asPhone('GET', path)).status, path).toBe(401)
  await phone.goto('/projects')
  await expect(phone.getByRole('heading', { name: 'Sign in to your account' })).toBeVisible()

  const history = home.getByRole('region', { name: 'Sign-in history' }).getByRole('listitem')
  await expect(history).toHaveCount(3)
  await expect(history.nth(0)).toContainText('Firefox on Android')
  await expect(history.nth(0)).toContainText('Ended from another device')
  await expect(history.nth(1)).toContainText('Right password, but no code')
  await expect(history.nth(2)).toContainText('This browser')
})

test('a forgotten password is replaced with a link from an email', async () => {
  const askFor = async (email: string) => {
    await phone.goto('/login')
    await phone.getByRole('link', { name: 'Forgot your password?' }).click()
    await phone.getByLabel('Email').fill(email)
    await phone.getByRole('button', { name: 'Send the link' }).click()
    await expect(phone.getByRole('heading', { name: 'Check your email' })).toBeVisible()
  }
  await askFor('nobody@e2e.test')
  await askFor(OWNER.email)
  const link = (await takeEmail(OWNER.email, 'Choose a new password for TaskFlow')).match(/https?:\S+\/reset-password#token=\S+/)?.[0]
  expect(link?.startsWith(`${process.env.E2E_BASE_URL}/reset-password#token=`)).toBe(true)
  expect(await emailsTo('nobody@e2e.test')).toHaveLength(0)

  const choose = async (password: string) => {
    await phone.goto('about:blank') // otherwise only the part after the # changes, and the page stays
    await phone.goto(link!)
    await expect(phone).toHaveURL(/\/reset-password$/) // the token is out of the address
    await phone.getByRole('textbox', { name: /^New password/ }).fill(password)
    await phone.getByRole('textbox', { name: /^Confirm new password/ }).fill(password)
    await phone.getByRole('button', { name: 'Set the new password' }).click()
  }
  await choose(NEW_PASSWORD)
  await expectNotice(phone, 'Your new password is set.')
  await takeEmail(OWNER.email, 'Your TaskFlow password was changed')

  // Everybody who was signed in is not any more, and the link has done its work.
  await home.goto('/projects')
  await expect(home.getByRole('heading', { name: 'Sign in to your account' })).toBeVisible()
  await choose(`${NEW_PASSWORD}-2`)
  await expect(phone.getByRole('heading', { name: 'This link does not work' })).toBeVisible()

  // The old password is gone, and the new one does not replace the code.
  await submitLogin(home, OWNER.email, OWNER.password)
  await expect(home.getByRole('alert')).toContainText('Invalid email or password.')
  await submitLogin(home, OWNER.email, NEW_PASSWORD)
  await enterCode(home, codeIn(await takeEmail(OWNER.email, SIGN_IN_CODE)))
  await expect(home.getByRole('heading', { level: 1, name: 'Projects' })).toBeVisible()
})

test('nobody can look at the sign-ins and sessions of others', async ({ request }) => {
  const asOwner = apiWithToken(request, await tokenOf(home))
  const adminId = (JSON.parse((await asAdmin('GET', '/api/auth/me')).text) as { id: number }).id
  expect((await asOwner('GET', `/api/users/${adminId}/sign-ins`)).status).toBe(403)
  expect((await asOwner('DELETE', `/api/users/${adminId}/two-factor`)).status).toBe(403)
  const { id } = (JSON.parse((await asAdmin('GET', '/api/auth/me/sessions')).text) as { id: string }[])[0]
  expect((await asOwner('DELETE', `/api/auth/me/sessions/${id}`)).status).toBe(404)
  expect((await asAdmin('GET', '/api/auth/me')).status).toBe(200)
  for (const path of ['/api/auth/me/sessions', '/api/auth/me/sign-ins']) {
    expect((await apiWithToken(request, null)('GET', path)).status, path).toBe(401)
  }
})

test('an administrator helps somebody who cannot get codes', async ({ browser }) => {
  const admin = await newPage(browser)
  await signIn(admin, ADMIN)
  await admin.goto('/admin/users')
  await admin.getByRole('button', { name: 'Sign-in history of Nora Keeper' }).click()
  const history = dialog(admin, 'Sign-in history')
  await expect(history.getByRole('listitem').first()).toContainText('Signed in')
  await expect(history.getByText('Wrong password')).toBeVisible()
  await history.getByRole('button', { name: 'Close' }).click()

  await admin.getByRole('button', { name: 'Turn off two-factor sign-in for Nora Keeper' }).click()
  await dialog(admin, 'Turn off two-factor sign-in?').getByRole('button', { name: 'Turn off' }).click()
  await expectNotice(admin, 'Two-factor sign-in was turned off for Nora Keeper.')
  await takeEmail(OWNER.email, 'Two-factor sign-in was turned off')

  await phone.goto('/login')
  await submitLogin(phone, OWNER.email, NEW_PASSWORD)
  await expect(phone.getByText('Welcome back, Nora!')).toBeVisible()

  // Entries travel to the log in the background.
  await expect(async () => {
    const log = await asAdmin('GET', `/api/audit?subjectType=USER&subjectId=${ownerId}&size=100`)
    const actions = (JSON.parse(log.text) as { content: { action: string }[] }).content.map((entry) => entry.action)
    expect(actions).toEqual(
      expect.arrayContaining(['TWO_FACTOR_ENABLED', 'SESSION_ENDED', 'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET_BY_EMAIL', 'TWO_FACTOR_DISABLED']),
    )
  }).toPass({ timeout: 30_000 })
  await admin.context().close()
})

test('the new screens work without errors, also on a small phone', async ({ page }) => {
  const problems = [watchForProblems(home), watchForProblems(page)]
  for (const [width, height] of [[1280, 800], [375, 740], [320, 640]]) {
    const check = async (on: Page, path: string, heading: string) => {
      await on.setViewportSize({ width, height })
      await on.goto(path)
      await expect(on.getByRole('heading', { name: heading, exact: true })).toBeVisible()
      await expect(on.getByText(/^Loading .*…$/)).toHaveCount(0)
      const tooWide = await on.locator('html').evaluate((html) => html.scrollWidth - html.clientWidth)
      expect(tooWide, `${path} at ${width}`).toBeLessThanOrEqual(0)
    }
    await check(home, '/profile/security', 'Security')
    await check(home, '/profile', 'My profile')
    await check(page, '/forgot-password', 'Forgot your password?')
    await check(page, '/reset-password', 'This link does not work')
  }
  // Signed-out pages ask once whether there is still a session, and the answer is no.
  expect(problems.flat().filter((problem) => !/401/.test(problem))).toEqual([])
})

async function newPage(browser: Browser, options?: BrowserContextOptions): Promise<Page> {
  return (await browser.newContext(options)).newPage()
}

async function enterCode(page: Page, code: string) {
  await page.getByLabel('Code').fill(code)
  await page.getByRole('button', { name: 'Sign in', exact: true }).click()
}

/** The access token of a page, which it keeps in its memory only. */
async function tokenOf(page: Page): Promise<string> {
  const [request] = await Promise.all([
    page.waitForRequest((r) => r.url().includes('/api/projects') && Boolean(r.headers().authorization)),
    page.goto('/projects'),
  ])
  return request.headers().authorization.replace('Bearer ', '')
}

async function emailsTo(address: string): Promise<{ ID: string; Subject: string }[]> {
  const found = await mail.get(`${MAILBOX}/api/v1/search`, { params: { query: `to:${address}` } })
  return ((await found.json()) as { messages: { ID: string; Subject: string }[] }).messages
}

/** Waits for an email, takes it out of the mailbox and returns its text. */
async function takeEmail(address: string, subject: string): Promise<string> {
  let id = ''
  await expect(async () => {
    id = (await emailsTo(address)).find((message) => message.Subject === subject)?.ID ?? ''
    expect(id, `"${subject}" for ${address}`).not.toBe('')
  }).toPass({ timeout: 60_000 })
  const { Text } = (await (await mail.get(`${MAILBOX}/api/v1/message/${id}`)).json()) as { Text: string }
  await mail.delete(`${MAILBOX}/api/v1/messages`, { data: { IDs: [id] } })
  return Text
}

/** The six digits that stand on a line of their own. */
function codeIn(text: string): string {
  const code = text.match(/^\s*(\d{3}) ?(\d{3})\s*$/m)
  expect(code, text).not.toBeNull()
  return code![1] + code![2]
}
