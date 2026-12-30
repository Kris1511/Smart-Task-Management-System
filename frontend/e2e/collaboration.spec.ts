import { readFile } from 'node:fs/promises'
import { expect, test, type APIRequestContext, type Browser, type Locator, type Page, type WebSocket as Socket } from '@playwright/test'
import {
  ADMIN,
  apiAs,
  apiWithToken,
  dialog,
  expectNotice,
  newAccount,
  signIn,
  watchForProblems,
  type Account,
  type ApiCall,
} from './support.ts'

/*
 * Working together: comments with mentions, live updates, files and moving work between people, through the web app, the
 * gateway and all services. Has accounts and a project of its own, like task-features.spec.ts.
 *
 * Whatever is called "live" here is checked without reloading the page.
 */
test.describe.configure({ mode: 'serial' })

const LEAD = newAccount('Iris Editor', 'iris@e2e.test')
const WRITER = newAccount('Paul Writer', 'paul@e2e.test')
const HELPER = newAccount('Zoe Helper', 'zoe@e2e.test')
/** A project manager too, but not a member of this project. */
const OUTSIDER = newAccount('Otto Abroad', 'otto@e2e.test')

const PROJECT = 'Company handbook'
const CHAPTER = 'Write the first chapter'
const PICTURES = 'Choose the pictures'
const INDEX = 'Make the index'

const PDF = Buffer.from('%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n')
const NEW_PDF = Buffer.from('%PDF-1.7\n1 0 obj\n<< /Changed true >>\nendobj\n%%EOF\n')

let lead: Page
let writer: Page
let projectId: number
let chapter: number
let pictures: number

test.beforeAll(async ({ browser }) => {
  const api = (await browser.newContext()).request
  const admin = await apiAs(api, ADMIN)
  const create = async (call: ApiCall, path: string, data: unknown) => {
    const { status, text } = await call('POST', path, data)
    expect(status, `${path}: ${text}`).toBe(201)
    return (JSON.parse(text) as { id: number }).id
  }
  await create(admin, '/api/users', { ...LEAD, role: 'PROJECT_MANAGER' })
  await create(admin, '/api/users', { ...OUTSIDER, role: 'PROJECT_MANAGER' })
  const writerId = await create(admin, '/api/users', { ...WRITER, role: 'EMPLOYEE' })
  const helperId = await create(admin, '/api/users', { ...HELPER, role: 'EMPLOYEE' })

  const manager = await apiAs(api, LEAD)
  projectId = await create(manager, '/api/projects', { name: PROJECT, description: 'First edition' })
  lead = await open(browser, LEAD)
  writer = await open(browser, WRITER)
  await expectLive(writer)

  for (const userId of [writerId, helperId]) {
    const added = await manager('POST', `/api/projects/${projectId}/members`, { userId, projectRole: 'MEMBER' })
    expect(added.status, added.text).toBe(201)
  }
  chapter = await create(manager, '/api/tasks', { projectId, title: CHAPTER, assigneeUserId: writerId, estimatedMinutes: 120 })
  pictures = await create(manager, '/api/tasks', { projectId, title: PICTURES, assigneeUserId: writerId })
  await create(manager, '/api/tasks', { projectId, title: INDEX, assigneeUserId: writerId, estimatedMinutes: 30 })
})

test.afterAll(async () => {
  await Promise.all([lead, writer].map((page) => page?.context().close()))
})

test('membership and new tasks are announced at once', async () => {
  // Paul has been looking at the dashboard since before he became a member.
  await expect(bell(writer, 4)).toBeVisible()
  await bell(writer, 4).click()
  const news = notifications(writer)
  await expect(news.filter({ hasText: `added you to “${PROJECT}”` })).toHaveCount(1)
  await expect(news.filter({ hasText: CHAPTER })).toHaveCount(1)

  await writer.getByRole('button', { name: 'Mark all as read' }).click()
  await expect(bell(writer, 0)).toBeVisible()
  await writer.getByRole('button', { name: new RegExp(`^Mark as unread: .*${CHAPTER}`) }).click()
  await expect(bell(writer, 1)).toBeVisible()
  await writer.reload()
  await expect(bell(writer, 1)).toBeVisible()
  await writer.getByRole('button', { name: new RegExp(`^Mark as read: .*${CHAPTER}`) }).click()
  await expect(bell(writer, 0)).toBeVisible()
})

test('a mention reaches the person live, and the discussion goes on without reloading', async () => {
  await writer.goto('/dashboard')
  await expectLive(writer)
  await lead.goto(`/tasks/${chapter}`)
  await expectLive(lead)

  const field = lead.getByLabel('Add a comment')
  await field.pressSequentially('Please start with the greeting, @pa')
  await expect(lead.getByRole('listbox', { name: 'People to mention' }).getByRole('option')).toHaveText([/Paul Writer/])
  await field.press('Enter')
  await expect(field).toHaveValue('Please start with the greeting, @Paul Writer ')
  await lead.getByRole('button', { name: 'Post comment' }).click()
  await expect(comments(lead).filter({ hasText: 'Please start with the greeting' }).getByText('@Paul Writer', { exact: true })).toBeVisible()

  await expect(writer.getByText('You were mentioned', { exact: true })).toBeVisible()
  await expect(bell(writer, 1)).toBeVisible()
  await writer.getByRole('link', { name: 'Open task', exact: true }).click()
  await expect(writer).toHaveURL(`/tasks/${chapter}`)
  await expect(bell(writer, 0)).toBeVisible()
  await expect(comments(writer).filter({ hasText: LEAD.fullName })).toContainText('Please start with the greeting')

  await writer.getByLabel('Add a comment').fill('I will, tomorow.')
  await writer.getByRole('button', { name: 'Post comment' }).click()
  await expect(comments(lead).filter({ hasText: 'I will, tomorow.' }), 'live').toBeVisible()

  await writer.getByRole('button', { name: `Edit the comment by ${WRITER.fullName}` }).click()
  await writer.getByLabel('Edit your comment').fill('I will, tomorrow.')
  await writer.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(comments(lead).filter({ hasText: 'I will, tomorrow.' }), 'live').toBeVisible()
  await lead.getByRole('button', { name: `Edited. Show earlier texts of the comment by ${WRITER.fullName}` }).click()
  await expect(dialog(lead, 'Earlier texts').getByRole('listitem')).toContainText(['I will, tomorow.'])
  await lead.keyboard.press('Escape')

  // Iris manages the project, so she may delete his comment, but not put words into his mouth.
  await expect(lead.getByRole('button', { name: `Edit the comment by ${WRITER.fullName}` })).toHaveCount(0)
  await lead.getByRole('button', { name: `Delete the comment by ${WRITER.fullName}` }).click()
  await dialog(lead, 'Delete this comment?').getByRole('button', { name: 'Delete' }).click()
  await expect(comments(lead)).toHaveCount(1)
  await expect(comments(writer), 'live').toHaveCount(1)
})

test('the board of one person follows what another one does', async () => {
  await lead.goto(`/tasks?projectId=${projectId}&view=board`)
  await expect(lead.getByRole('region', { name: 'To do (3)' })).toBeVisible()
  await expectLive(lead)

  await writer.goto(`/tasks/${chapter}`)
  await writer.getByLabel(`Status of ${CHAPTER}`).selectOption({ label: 'In progress' })
  await expectNotice(writer, 'Status changed to In progress.')
  await expect(lead.getByRole('region', { name: 'In progress (1)' }).getByRole('listitem').filter({ hasText: CHAPTER })).toBeVisible()
})

test('files are added, downloaded, replaced and deleted, and only real documents are accepted', async () => {
  await writer.goto(`/tasks/${chapter}`)
  await lead.goto(`/tasks/${chapter}`)
  await expectLive(lead)
  const choose = writer.getByLabel('Choose files')

  await writer.getByRole('button', { name: 'Add files' }).click()
  await choose.setInputFiles([
    { name: 'Outline.pdf', mimeType: 'application/pdf', buffer: PDF },
    { name: 'virus.exe', mimeType: 'application/pdf', buffer: PDF },
    { name: 'Not a picture.png', mimeType: 'image/png', buffer: Buffer.from('<script>alert(1)</script>') },
  ])
  const problems = writer.getByRole('region', { name: 'Files' }).getByRole('alert')
  await expect(problems).toContainText('“virus.exe” cannot be added.')
  await expect(problems).toContainText('is not a valid PNG file')
  await expect(files(writer)).toHaveCount(1)
  await expect(files(lead), 'live').toContainText(['Outline.pdf'])

  expect(await download(lead, 'Outline.pdf')).toEqual(PDF)

  await writer.getByRole('button', { name: 'Replace Outline.pdf' }).click()
  await choose.setInputFiles({ name: 'Outline 2.pdf', mimeType: 'application/pdf', buffer: NEW_PDF })
  await expect(files(lead), 'live').toContainText(['Outline 2.pdf'])
  expect(await download(lead, 'Outline 2.pdf')).toEqual(NEW_PDF)

  await lead.getByRole('button', { name: 'Delete Outline 2.pdf' }).click()
  await dialog(lead, 'Delete "Outline 2.pdf"?').getByRole('button', { name: 'Delete' }).click()
  await expect(files(lead)).toHaveCount(0)
  await expect(files(writer), 'live').toHaveCount(0)
  const history = lead.getByRole('region', { name: 'History' })
  await expect(history).toContainText('Outline 2.pdf')

  // A project has files too.
  await lead.goto(`/projects/${projectId}`)
  await lead.getByRole('button', { name: 'Add files' }).click()
  await lead.getByLabel('Choose files').setInputFiles({ name: 'Style guide.pdf', mimeType: 'application/pdf', buffer: PDF })
  await writer.goto(`/projects/${projectId}`)
  await expect(files(writer)).toContainText(['Style guide.pdf'])
  await expect(writer.getByRole('button', { name: 'Delete Style guide.pdf' })).toHaveCount(0)
  expect(await download(writer, 'Style guide.pdf')).toEqual(PDF)
})

test('a manager moves tasks from one person to another', async () => {
  await lead.goto('/team')
  await lead.getByRole('link', { name: 'Workload' }).click()
  const row = (person: Account) => lead.getByRole('table', { name: 'Workload per person' }).getByRole('row', { name: person.fullName })
  await expect(row(WRITER)).toContainText('2 h 30 min')
  await expect(row(WRITER)).toContainText('1 without estimate')
  await expect(lead.getByRole('figure', { name: 'Open tasks per person' })).toContainText(WRITER.fullName)

  await lead.getByRole('button', { name: `Move tasks of ${WRITER.fullName}` }).click()
  const form = dialog(lead, `Move tasks of ${WRITER.fullName}`)
  await form.getByRole('checkbox', { name: PICTURES }).check()
  await form.getByRole('checkbox', { name: INDEX }).check()
  await form.getByLabel('Give them to').selectOption({ label: `${HELPER.fullName} — 0 open (Light)` })
  await form.getByRole('button', { name: 'Move tasks' }).click()
  await expectNotice(lead, `2 tasks were moved from ${WRITER.fullName} to ${HELPER.fullName}.`)
  await expect(row(HELPER)).toContainText('30 min')
  await expect(row(WRITER)).toContainText('2 h')
  await expect(row(WRITER)).not.toContainText('without estimate')

  await writer.goto('/tasks/my')
  await expect(writer.getByRole('table', { name: 'My tasks' }).getByRole('row', { name: CHAPTER })).toHaveCount(1)
  await expect(writer.getByRole('table', { name: 'My tasks' }).getByRole('row', { name: PICTURES })).toHaveCount(0)
  // Employees see the numbers of their projects, but have nothing to move.
  await writer.goto('/team/workload')
  await expect(writer.getByRole('row', { name: HELPER.fullName })).toBeVisible()
  await expect(writer.getByRole('button', { name: /^Move tasks/ })).toHaveCount(0)
})

test('two people changing a project do not overwrite each other', async ({ request }) => {
  await lead.goto(`/projects/${projectId}`)
  await lead.getByRole('button', { name: 'Edit', exact: true }).click()
  const form = dialog(lead, 'Edit project')
  await form.getByLabel('Project name').fill('My name for it')

  const admin = await apiAs(request, ADMIN)
  const { version } = JSON.parse((await admin('GET', `/api/projects/${projectId}`)).text) as { version: number }
  const other = await admin('PUT', `/api/projects/${projectId}`, { name: PROJECT, description: 'Second edition', status: 'ACTIVE', version })
  expect(other.status, other.text).toBe(200)

  await form.getByRole('button', { name: 'Save' }).click()
  await expect(form.getByRole('alert')).toContainText('was changed by someone else')
  await form.getByRole('button', { name: 'Cancel' }).click()
  await lead.reload()
  await expect(lead.getByRole('heading', { level: 1, name: PROJECT })).toBeVisible()
  await expect(lead.getByText('Second edition')).toBeVisible()
})

test('people without the right are refused, whatever they send', async ({ request }) => {
  const manager = await apiAs(request, LEAD)
  const posted = await manager('POST', `/api/tasks/${chapter}/comments`, { body: 'Only for the project' })
  expect(posted.status, posted.text).toBe(201)
  const comment = (JSON.parse(posted.text) as { id: number }).id
  const taskFile = await uploadAs(request, LEAD, `/api/tasks/${chapter}/attachments`)
  const projectFile = await uploadAs(request, LEAD, `/api/projects/${projectId}/attachments`)
  const helperId = (JSON.parse((await manager('GET', `/api/projects/${projectId}/members`)).text) as { userId: number; fullName: string }[]).find(
    (m) => m.fullName === HELPER.fullName,
  )!.userId

  await test.step('someone who is not in the project', async () => {
    const api = await apiAs(request, OUTSIDER)
    const refused: Array<[string, string, unknown?]> = [
      ['GET', `/api/tasks/${chapter}/comments`],
      ['POST', `/api/tasks/${chapter}/comments`, { body: 'Hello' }],
      ['PUT', `/api/tasks/${chapter}/comments/${comment}`, { body: 'Hello' }],
      ['DELETE', `/api/tasks/${chapter}/comments/${comment}`],
      ['GET', `/api/tasks/${chapter}/comments/${comment}/versions`],
      ['GET', `/api/tasks/${chapter}/attachments`],
      ['GET', `/api/tasks/${chapter}/attachments/${taskFile}/content`],
      ['DELETE', `/api/tasks/${chapter}/attachments/${taskFile}`],
      ['GET', `/api/projects/${projectId}/attachments`],
      ['GET', `/api/projects/${projectId}/attachments/${projectFile}/content`],
      ['DELETE', `/api/projects/${projectId}/attachments/${projectFile}`],
      ['POST', '/api/tasks/reassign', { taskIds: [chapter], assigneeUserId: helperId }],
    ]
    for (const [method, path, body] of refused) {
      expect.soft((await api(method, path, body)).status, `${method} ${path}`).toBe(404)
    }
    for (const path of ['team', 'notifications', 'tasks?open=true']) {
      const { status, text } = await api('GET', `/api/${path}`)
      expect.soft(status, path).toBe(200)
      for (const secret of [PROJECT, CHAPTER, WRITER.fullName, HELPER.fullName]) {
        expect.soft(text, `${path} must not mention "${secret}"`).not.toContain(secret)
      }
    }
  })

  await test.step('a member without the role', async () => {
    const api = await apiAs(request, WRITER)
    const refused: Array<[string, string, unknown?]> = [
      ['PUT', `/api/tasks/${chapter}/comments/${comment}`, { body: 'Changed' }],
      ['DELETE', `/api/tasks/${chapter}/comments/${comment}`],
      ['DELETE', `/api/tasks/${chapter}/attachments/${taskFile}`],
      ['DELETE', `/api/projects/${projectId}/attachments/${projectFile}`],
      ['POST', '/api/tasks/reassign', { taskIds: [chapter], assigneeUserId: helperId }],
    ]
    for (const [method, path, body] of refused) {
      expect.soft((await api(method, path, body)).status, `${method} ${path}`).toBe(403)
    }
    expect.soft((await api('GET', `/api/projects/${projectId}/attachments/${taskFile + 1000}/content`)).status).toBe(404)
  })

  await test.step('someone without a session', async () => {
    const anonymous = apiWithToken(request, null)
    for (const path of [`tasks/${chapter}/comments`, `tasks/${chapter}/attachments/${taskFile}/content`, `projects/${projectId}/attachments`]) {
      expect.soft((await anonymous('GET', `/api/${path}`)).status, path).toBe(401)
    }
    expect.soft(await liveAnswer(lead, 'not a token'), 'a live connection with a wrong token').toEqual({ code: 4401, messages: [] })
  })

  await test.step('nothing was changed by the attempts', async () => {
    const after = JSON.parse((await manager('GET', `/api/tasks/${chapter}`)).text) as { assignee: { fullName: string } }
    expect(after.assignee.fullName).toBe(WRITER.fullName)
    expect((await manager('GET', `/api/tasks/${chapter}/comments`)).text).toContain('Only for the project')
    expect((await manager('GET', `/api/tasks/${chapter}/attachments`)).text).toContain('Notes.pdf')
  })
})

test('nobody outside the project hears of it', async ({ browser }) => {
  const page = await open(browser, OUTSIDER)
  await expectLive(page)
  const frames: string[] = []
  liveSockets.get(page)!.on('framereceived', ({ payload }) => frames.push(String(payload)))

  // Paul hears of it; by then Otto would have too.
  await writer.goto('/dashboard')
  await expectLive(writer)
  await lead.goto(`/tasks/${chapter}`)
  await lead.getByLabel('Add a comment').fill(`A secret for @${WRITER.fullName}`)
  await lead.getByRole('button', { name: 'Post comment' }).click()
  await expect(writer.getByText('You were mentioned', { exact: true })).toBeVisible()
  await page.waitForTimeout(1_000)
  expect(frames.filter((f) => /"notification"|project-changed/.test(f))).toEqual([])
  await expect(bell(page, 0)).toBeVisible()
  await page.context().close()
})

test('the new screens open without errors', async () => {
  for (const page of [lead, writer]) {
    await page.goto('/team')
    const problems = watchForProblems(page)
    for (const [path, heading] of [
      ['/team/workload', 'Team workload'],
      [`/tasks/${pictures}`, PICTURES],
      [`/projects/${projectId}`, PROJECT],
      ['/notifications', 'Notifications'],
      ['/settings', 'Settings'],
      ['/help', 'Help & Support'],
    ]) {
      await page.goto(path)
      await expect(page.getByRole('heading', { level: 1, name: heading, exact: true })).toBeVisible()
      await expect(page.getByText(/^Loading .*…$/)).toHaveCount(0)
      await expect(page.getByRole('alert')).toHaveCount(0)
    }
    expect(problems).toEqual([])
  }
})

/** The live connection of each page, once the server has accepted it. */
const liveSockets = new Map<Page, Socket>()

/** A browser session of its own, in which somebody is signed in. */
async function open(browser: Browser, account: Account): Promise<Page> {
  const page = await (await browser.newContext()).newPage()
  page.on('websocket', (socket) => {
    socket.on('framereceived', ({ payload }) => {
      if (String(payload).includes('"ready"')) liveSockets.set(page, socket)
    })
  })
  // Loading another document ends the connection of the one before.
  page.on('request', (request) => {
    if (request.isNavigationRequest() && request.frame() === page.mainFrame()) liveSockets.delete(page)
  })
  await signIn(page, account)
  return page
}

async function expectLive(page: Page) {
  await expect.poll(() => liveSockets.get(page)?.isClosed(), { message: 'connected for live updates' }).toBe(false)
}

/** The bell in the header with this number of unread notifications, without reloading. */
function bell(page: Page, unread: number): Locator {
  const name = unread === 0 ? 'Notifications' : `Notifications, ${unread} unread`
  return page.getByRole('banner').getByRole('link', { name, exact: true })
}

function notifications(page: Page): Locator {
  return page.getByRole('list', { name: 'Notifications' }).getByRole('listitem')
}

function comments(page: Page): Locator {
  return page.getByRole('region', { name: 'Comments' }).getByRole('listitem')
}

function files(page: Page): Locator {
  return page.getByRole('region', { name: 'Files' }).getByRole('list', { name: 'Files' }).getByRole('listitem')
}

async function download(page: Page, name: string): Promise<Buffer> {
  const [file] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: `Download ${name}` }).click()])
  expect(file.suggestedFilename()).toBe(name)
  return readFile(await file.path())
}

async function uploadAs(request: APIRequestContext, account: Account, path: string): Promise<number> {
  const login = await request.post('/api/auth/login', { data: { email: account.email, password: account.password } })
  const { accessToken } = (await login.json()) as { accessToken: string }
  const answer = await request.post(path, {
    headers: { Authorization: `Bearer ${accessToken}` },
    multipart: { file: { name: 'Notes.pdf', mimeType: 'application/pdf', buffer: PDF } },
  })
  expect(answer.status(), await answer.text()).toBe(201)
  return ((await answer.json()) as { id: number }).id
}

/** Opens a live connection by hand, signs in with this token, and returns how the server ended it. */
function liveAnswer(page: Page, token: string): Promise<{ code: number; messages: string[] }> {
  return page.evaluate(
    ({ url, value }) =>
      new Promise<{ code: number; messages: string[] }>((resolve) => {
        const messages: string[] = []
        const socket = new WebSocket(url)
        socket.onopen = () => socket.send(JSON.stringify({ type: 'sign-in', token: value }))
        socket.onmessage = (event) => messages.push(String(event.data))
        socket.onclose = (event) => resolve({ code: event.code, messages })
      }),
    { url: `${new URL(page.url()).origin.replace('http', 'ws')}/api/notifications/live`, value: token },
  )
}
