import { readFile } from 'node:fs/promises'
import { expect, test, type Page } from '@playwright/test'
import {
  ADMIN,
  apiAs,
  apiWithToken,
  dateFromToday,
  dialog,
  expectNotice,
  expectUnread,
  idInUrl,
  newAccount,
  signIn,
  submitLogin,
  watchForProblems,
  type Account,
} from './support.ts'

/*
 * The main workflow through the web app, the gateway and all four services, on a system that starts empty.
 * Covers the end-to-end scenarios of CLAUDE.md §14; the numbers in the test names are theirs.
 * task-features.spec.ts continues on the same system with the board, dependencies, recurring tasks and time tracking;
 * without-redis.spec.ts covers the same system once its cache is gone.
 */
test.describe.configure({ mode: 'serial' })

const MANAGER = newAccount('Maya Manager', 'maya@e2e.test')
const EMPLOYEE = newAccount('Evan Employee', 'evan@e2e.test')
/** Also a project manager, so only the missing membership keeps this person out of Maya's project. */
const OUTSIDER = newAccount('Olga Outsider', 'olga@e2e.test')

const PROJECT = 'Website relaunch'
const TASK = 'Write the launch plan'
const OPEN_TASK = 'Collect feedback'

// Everyone keeps their own browser session open, as people at different computers would.
let admin: Page
let manager: Page
let employee: Page
let outsider: Page
let projectId: number
let taskId: number
let openTaskId: number

test.beforeAll(async ({ browser }) => {
  const open = async () => (await browser.newContext()).newPage()
  admin = await open()
  manager = await open()
  employee = await open()
  outsider = await open()
})

test.afterAll(async () => {
  await Promise.all([admin, manager, employee, outsider].map((page) => page?.context().close()))
})

test('1: only the right password signs in, then the requested page opens', async () => {
  await admin.goto('/projects')
  await expect(admin.getByRole('heading', { name: 'Sign in to your account' })).toBeVisible()

  await submitLogin(admin, ADMIN.email, 'not-the-password-1')
  await expect(admin.getByRole('alert')).toHaveText('Invalid email or password.')

  // The same answer for an address that has no account, so nobody can find out who has one.
  await submitLogin(admin, 'nobody@e2e.test', 'not-the-password-1')
  await expect(admin.getByRole('alert')).toHaveText('Invalid email or password.')

  await submitLogin(admin, ADMIN.email, ADMIN.password)
  await expect(admin.getByRole('heading', { level: 1, name: 'Projects' })).toBeVisible()
  await expect(admin).toHaveURL(/\/projects$/)
})

test('2: an administrator creates accounts and controls who can sign in', async () => {
  await admin.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'User Management' }).click()

  const create = async (account: Account, role: string) => {
    await admin.getByRole('button', { name: 'Add user' }).click()
    const form = dialog(admin, 'Add user')
    await form.getByLabel('Full name').fill(account.fullName)
    await form.getByLabel('Email').fill(account.email)
    await form.getByLabel('Initial password').fill(account.password)
    await form.getByLabel('Role').selectOption({ label: role })
    await form.getByRole('button', { name: 'Create user' }).click()
    await expectNotice(admin, `${account.fullName} was added as ${role}.`)
  }
  await create(MANAGER, 'Project Manager')
  await create(EMPLOYEE, 'Employee')
  await create(OUTSIDER, 'Project Manager')

  const setStatus = async (account: Account, status: 'Active' | 'Inactive') => {
    await admin.getByRole('button', { name: `Edit ${account.fullName}` }).click()
    const form = dialog(admin, `Edit ${account.fullName}`)
    await form.getByLabel('Status').selectOption({ label: status })
    await form.getByRole('button', { name: 'Save changes' }).click()
    if (status === 'Inactive') {
      await dialog(admin, `Deactivate ${account.fullName}?`).getByRole('button', { name: 'Deactivate' }).click()
    }
    await expectNotice(admin, `Changes to ${account.fullName} were saved.`)
    await expect(admin.getByRole('row', { name: account.email }).getByText(status, { exact: true })).toBeVisible()
  }
  await setStatus(OUTSIDER, 'Inactive')
  await outsider.goto('/login')
  await submitLogin(outsider, OUTSIDER.email, OUTSIDER.password)
  await expect(outsider.getByRole('alert')).toHaveText('Invalid email or password.')

  await setStatus(OUTSIDER, 'Active')
  await signIn(outsider, OUTSIDER)
})

test('3: a project manager creates a project', async () => {
  await signIn(manager, MANAGER)
  await expect(manager.getByText('No projects yet')).toBeVisible()

  await manager.getByRole('link', { name: 'Go to projects' }).click()
  await manager.getByRole('button', { name: 'New project' }).first().click()
  const form = dialog(manager, 'New project')
  await form.getByLabel('Project name').fill(PROJECT)
  await form.getByLabel('Description').fill('New pages, new design.')
  await form.getByRole('button', { name: 'Create project' }).click()

  await expectNotice(manager, `Project "${PROJECT}" was created.`)
  await expect(manager.getByRole('heading', { level: 1, name: PROJECT })).toBeVisible()
  await expect(manager.getByText('You are the owner')).toBeVisible()
  projectId = idInUrl(manager)
})

test('4: the project manager adds a member', async () => {
  await manager.getByRole('button', { name: 'Add member' }).click()
  const form = dialog(manager, 'Add member')
  await form.getByLabel('Search people').fill('evan')
  await form.getByRole('list', { name: 'People' }).getByRole('button', { name: EMPLOYEE.fullName }).click()
  await form.getByRole('button', { name: `Add ${EMPLOYEE.fullName}` }).click()

  await expectNotice(manager, `${EMPLOYEE.fullName} was added as a project member.`)
  await expect(manager.getByRole('table', { name: 'Project members' }).getByRole('row')).toHaveCount(3) // header + 2
})

test('5: the project manager creates tasks and assigns one', async () => {
  await manager.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Tasks', exact: true }).click()

  const createTask = async (title: string, assignee: Account | null) => {
    await manager.getByRole('button', { name: 'New task' }).first().click()
    const form = dialog(manager, 'New task')
    await form.getByLabel('Project').selectOption({ label: PROJECT })
    await form.getByLabel('Title').fill(title)
    if (assignee) {
      // Only members can be assigned; Olga is not one.
      await expect(form.getByLabel('Assignee').getByRole('option')).toHaveText([
        'Unassigned',
        MANAGER.fullName, // the owner comes first
        EMPLOYEE.fullName,
      ])
      await form.getByLabel('Assignee').selectOption({ label: assignee.fullName })
      await form.getByLabel('Priority').selectOption({ label: 'High' })
      await form.getByLabel('Due date').fill(dateFromToday(7))
    }
    await form.getByRole('button', { name: 'Create task' }).click()
    await expectNotice(manager, `Task "${title}" was created.`)
    return idInUrl(manager)
  }

  taskId = await createTask(TASK, EMPLOYEE)
  await expect(manager.getByRole('region', { name: 'Details' })).toContainText(EMPLOYEE.fullName)
  await manager.getByRole('link', { name: 'All tasks' }).click()
  openTaskId = await createTask(OPEN_TASK, null)
})

test('9 (before): the dashboard shows exactly what exists', async () => {
  await manager.goto('/dashboard')
  await expectDashboard(manager, {
    activeProjects: '1',
    utilization: '50%', // one of the two members has open work
    completionTime: 'Unavailable', // nothing is finished yet
    status: 'of 2 tasks: To do 2 (100%), In progress 0 (0%), In review 0 (0%), Done 0 (0%), Blocked 0 (0%)',
    priority: '2 total',
    openTasksOfEmployee: '1',
  })
})

test('6: the employee sees the assigned task, without the manager controls', async () => {
  await signIn(employee, EMPLOYEE)
  await employee.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Tasks', exact: true }).click()
  await expect(employee.getByRole('table', { name: 'Tasks' }).getByRole('row')).toHaveCount(3) // header + both tasks

  await employee.getByRole('link', { name: 'My tasks' }).click()
  const mine = employee.getByRole('table', { name: 'My tasks' })
  await expect(mine.getByRole('row')).toHaveCount(2)
  await expect(mine.getByRole('link', { name: TASK })).toBeVisible()
  await expect(employee.getByRole('button', { name: 'New task' })).toHaveCount(0)
})

test('8: a notification leads the employee to the task', async () => {
  await expectUnread(employee, 2)
  await employee.getByRole('link', { name: 'Notifications, 2 unread' }).click()
  const news = employee.getByRole('list', { name: 'Notifications' }).getByRole('listitem')
  await expect(news).toHaveCount(2)
  await expect(news.filter({ hasText: 'Added to a project' })).toContainText(`${MANAGER.fullName} added you to “${PROJECT}”.`)
  const item = news.filter({ hasText: 'Task assigned to you' })
  await expect(item).toHaveCount(1)
  await expect(item).toContainText(MANAGER.fullName)
  await expect(item).toContainText(TASK)

  await item.getByRole('link', { name: 'Open task' }).click()
  await expect(employee.getByRole('heading', { level: 1, name: TASK })).toBeVisible()
  await expect(employee).toHaveURL(new RegExp(`/tasks/${taskId}$`))
  await expectUnread(employee, 1) // the project's is still unread
})

test('7: the employee moves the task forward and the manager is told', async () => {
  await expect(employee.getByRole('button', { name: 'Edit' })).toHaveCount(0)
  await expect(employee.getByRole('button', { name: 'Delete' })).toHaveCount(0)

  const status = employee.getByLabel(`Status of ${TASK}`)
  await status.selectOption({ label: 'In progress' })
  await expectNotice(employee, 'Status changed to In progress.')
  await employee.getByLabel('Add a comment').fill('First draft is ready.')
  await employee.getByRole('button', { name: 'Post comment' }).click()
  await expect(employee.getByRole('region', { name: 'Comments' }).getByText('First draft is ready.')).toBeVisible()
  await status.selectOption({ label: 'Done' })
  await expectNotice(employee, 'Status changed to Done.')

  const history = employee.getByRole('region', { name: 'History' }).getByRole('listitem')
  await expect(history.filter({ hasText: `${EMPLOYEE.fullName} changed the status from To do to In progress` })).toHaveCount(1)
  await expect(history.filter({ hasText: `${EMPLOYEE.fullName} changed the status from In progress to Done` })).toHaveCount(1)
  await expect(history.filter({ hasText: `${MANAGER.fullName} created the task` })).toHaveCount(1)

  await expectUnread(manager, 3)
  await manager.getByRole('link', { name: 'Notifications, 3 unread' }).click()
  const news = manager.getByRole('list', { name: 'Notifications' }).getByRole('listitem')
  await expect(news).toHaveCount(3)
  await expect(news.filter({ hasText: 'from To do to In progress' })).toHaveCount(1)
  await expect(news.filter({ hasText: 'First draft is ready.' })).toHaveCount(1)
  await expect(news.filter({ hasText: 'from In progress to Done' })).toHaveCount(1)
  await manager.getByRole('button', { name: 'Mark all as read' }).click()
  await expect(manager.getByRole('button', { name: 'Mark all as read' })).toBeDisabled()
  await expectUnread(manager, 0)
})

test('9 (after): the dashboard follows the change, for the administrator too', async () => {
  for (const page of [manager, admin]) {
    await page.goto('/dashboard')
    await expectDashboard(page, {
      activeProjects: '1',
      utilization: '0%',
      completionTime: '0.0 days', // created and finished within this test run
      status: 'of 2 tasks: To do 1 (50%), In progress 0 (0%), In review 0 (0%), Done 1 (50%), Blocked 0 (0%)',
      priority: '1 total',
      openTasksOfEmployee: '0',
    })
  }
})

test('11: unchanged figures come from the cache, and a change clears it at once', async ({ request }) => {
  interface Summary {
    generatedAt: string
    teamActivity: { totalEvents: number }
  }
  const api = await apiAs(request, MANAGER)
  const adminApi = await apiAs(request, ADMIN)
  const dashboard = async (call: typeof api) => JSON.parse((await call('GET', '/api/dashboard/summary')).text) as Summary

  const [first, firstOfAdmin] = [await dashboard(api), await dashboard(adminApi)]
  expect(await dashboard(api), 'the same copy, with the time it was made').toEqual(first)

  // Written by the task's own reporter, and nobody is assigned: no notification that later tests would trip over.
  expect((await api('POST', `/api/tasks/${openTaskId}/comments`, { body: 'Survey sent.' })).status).toBe(201)

  for (const [call, before] of [[api, first], [adminApi, firstOfAdmin]] as const) {
    const after = await dashboard(call)
    expect(after.generatedAt).not.toBe(before.generatedAt)
    expect(after.teamActivity.totalEvents).toBe(first.teamActivity.totalEvents + 1)
  }
})

test("10: a project manager who is not a member cannot reach the project's data", async ({ request }) => {
  await test.step('in the web app', async () => {
    await outsider.goto('/projects')
    await expect(outsider.getByText('No projects yet')).toBeVisible()
    await outsider.goto(`/projects/${projectId}`)
    await expect(outsider.getByText('Project not found')).toBeVisible()
    await outsider.goto(`/tasks/${taskId}`)
    await expect(outsider.getByText('Task not found')).toBeVisible()
  })

  await test.step('with direct requests', async () => {
    const api = await apiAs(request, OUTSIDER)
    const outsiderId = (JSON.parse((await api('GET', '/api/auth/me')).text) as { id: number }).id
    const project = `/api/projects/${projectId}`
    const task = `/api/tasks/${taskId}`
    const taken = { name: 'Taken over', description: null, status: 'ACTIVE', startDate: null, endDate: null }
    const refused: Array<[string, string, unknown?]> = [
      ['GET', project],
      ['PUT', project, taken],
      ['DELETE', project],
      ['POST', `${project}/restore`],
      ['GET', `${project}/members`],
      ['POST', `${project}/members`, { userId: outsiderId, projectRole: 'MANAGER' }],
      ['DELETE', `${project}/members/${outsiderId}`],
      ['GET', task],
      ['PUT', task, { title: 'Taken over', description: null, assigneeUserId: outsiderId, status: 'DONE', priority: 'LOW', dueAt: null }],
      ['PATCH', `${task}/status`, { status: 'BLOCKED' }],
      ['DELETE', task],
      ['GET', `${task}/comments`],
      ['POST', `${task}/comments`, { body: 'Hello' }],
      ['GET', `${task}/history`],
      ['POST', '/api/tasks', { projectId, title: 'Smuggled in' }],
      ['GET', `/api/tasks?projectId=${projectId}`],
      ['GET', `/api/team?projectId=${projectId}`],
      ['GET', `/api/analytics?projectId=${projectId}`],
      ['GET', `/api/reports/projects?projectId=${projectId}`],
      ['GET', `/api/reports/tasks.csv?projectId=${projectId}`],
    ]
    for (const [method, path, body] of refused) {
      expect.soft((await api(method, path, body)).status, `${method} ${path}`).toBe(404)
    }

    // Lists and totals answer, but without a trace of the project, its tasks or its people.
    const lists = ['projects', 'tasks', `tasks/progress?projectIds=${projectId}`, 'dashboard/summary', 'team', 'analytics']
    for (const path of [...lists, 'reports/projects', 'reports/projects.csv', 'reports/tasks.csv', 'notifications']) {
      const { status, text } = await api('GET', `/api/${path}`)
      expect.soft(status, path).toBe(200)
      for (const secret of [PROJECT, TASK, OPEN_TASK, EMPLOYEE.fullName, MANAGER.fullName]) {
        expect.soft(text, `${path} must not mention "${secret}"`).not.toContain(secret)
      }
    }
  })

  await test.step('nothing was changed by the attempts', async () => {
    await manager.goto(`/projects/${projectId}`)
    await expect(manager.getByRole('heading', { level: 1, name: PROJECT })).toBeVisible()
    await expect(manager.getByRole('table', { name: 'Project members' }).getByRole('row')).toHaveCount(3)
    await manager.goto(`/tasks/${taskId}`)
    await expect(manager.getByLabel(`Status of ${TASK}`)).toHaveValue('DONE')
    await expect(manager.getByRole('region', { name: 'Comments' }).getByRole('listitem')).toHaveCount(1)
  })
})

test('10: a member without the role, and someone without a session, are refused', async ({ request }) => {
  await employee.goto('/admin/users')
  await expect(employee.getByText("You don't have access to this page")).toBeVisible()

  const api = await apiAs(request, EMPLOYEE)
  const forbidden: Array<[string, string, unknown?]> = [
    ['GET', '/api/users'],
    ['POST', '/api/users', { fullName: 'X', email: 'x@e2e.test', password: 'Some-Pass-123', role: 'ADMIN' }],
    ['POST', '/api/projects', { name: 'Mine' }],
    ['PUT', `/api/projects/${projectId}`, { name: 'Mine', status: 'ACTIVE' }],
    ['DELETE', `/api/projects/${projectId}`],
    ['POST', '/api/tasks', { projectId, title: 'Mine' }],
    ['PATCH', `/api/tasks/${openTaskId}/status`, { status: 'DONE' }], // not the assignee
    ['DELETE', `/api/tasks/${taskId}`],
    ['GET', '/api/reports/projects'],
    ['GET', '/api/reports/tasks.csv'],
  ]
  for (const [method, path, body] of forbidden) {
    expect.soft((await api(method, path, body)).status, `${method} ${path}`).toBe(403)
  }

  for (const [who, token] of [['no token', null], ['an invented token', 'eyJhbGciOiJub25lIn0.eyJzdWIiOiIxIn0.']] as const) {
    const anonymous = apiWithToken(request, token)
    for (const path of ['auth/me', 'users', 'projects', 'tasks', 'dashboard/summary', 'team', 'analytics', 'reports/projects', 'notifications']) {
      expect.soft((await anonymous('GET', `/api/${path}`)).status, `${path} with ${who}`).toBe(401)
    }
  }
})

test('removing a member takes away access and frees the open tasks', async () => {
  await manager.goto(`/tasks/${openTaskId}`)
  await manager.getByRole('button', { name: 'Edit', exact: true }).click()
  const form = dialog(manager, 'Edit task')
  await form.getByLabel('Assignee').selectOption({ label: EMPLOYEE.fullName })
  await form.getByRole('button', { name: 'Save changes' }).click()
  await expectNotice(manager, 'Task details were saved.')
  await employee.goto('/tasks/my')
  await expect(employee.getByRole('link', { name: OPEN_TASK })).toBeVisible()

  await manager.goto(`/projects/${projectId}`)
  await manager.getByRole('button', { name: `Remove ${EMPLOYEE.fullName}` }).click()
  await dialog(manager, `Remove ${EMPLOYEE.fullName}?`).getByRole('button', { name: 'Remove' }).click()
  await expectNotice(manager, `${EMPLOYEE.fullName} was removed from the project.`)

  await employee.goto(`/projects/${projectId}`)
  await expect(employee.getByText('Project not found')).toBeVisible()
  await employee.goto('/tasks')
  await expect(employee.getByText('No tasks yet')).toBeVisible()

  await expect(async () => {
    await manager.goto(`/tasks/${openTaskId}`)
    await expect(manager.getByRole('region', { name: 'Details' }).getByText('Unassigned')).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 30_000 })
})

const SCREENS_FOR_EVERYONE = [
  ['Dashboard', 'Dashboard'],
  ['Tasks', 'Tasks'],
  ['Projects', 'Projects'],
  ['Analytics', 'Analytics'],
  ['Calendar', 'Calendar'],
  ['Team Members', 'Team members'],
  ['Settings', 'Settings'],
  ['Help & Support', 'Help & Support'],
]
const SCREENS_FOR_MANAGERS = [...SCREENS_FOR_EVERYONE, ['Reports', 'Reports']]
const SCREENS_FOR_ADMINS = [
  ...SCREENS_FOR_MANAGERS,
  ['User Management', 'User management'],
  ['Audit Log', 'Audit log'],
  ['System Status', 'System status'],
]

for (const [role, screens, getPage] of [
  ['an administrator', SCREENS_FOR_ADMINS, () => admin],
  ['a project manager', SCREENS_FOR_MANAGERS, () => manager],
  ['an employee', SCREENS_FOR_EVERYONE, () => employee],
] as const) {
  test(`every screen opens without errors for ${role}`, async () => {
    const page = getPage()
    await page.goto('/profile')
    await expect(page.getByRole('heading', { level: 1, name: 'My profile' })).toBeVisible()
    const problems = watchForProblems(page)

    const nav = page.getByRole('navigation', { name: 'Main' })
    await expect(nav.getByRole('link')).toHaveCount(screens.length)
    for (const [link, heading] of screens) {
      await nav.getByRole('link', { name: link, exact: true }).click()
      if (link === 'Dashboard' && role === 'an employee') {
        await expect(page.getByText('No projects yet')).toBeVisible() // Evan was removed from the only project
      } else {
        await expect(page.getByRole('heading', { level: 1, name: heading })).toBeVisible()
      }
      // Only once the data has arrived is it certain that no error message follows.
      await expect(page.getByText(/^Loading .*…$/)).toHaveCount(0)
      await expect(page.getByRole('alert')).toHaveCount(0)
    }
    expect(problems).toEqual([])
  })
}

test('the task report downloads as a file', async () => {
  await manager.goto('/reports')
  const [download] = await Promise.all([
    manager.waitForEvent('download'),
    manager.getByRole('button', { name: /^Download task.* \(CSV\)$/ }).click(),
  ])
  expect(download.suggestedFilename()).toMatch(/\.csv$/)
  const csv = await readFile(await download.path(), 'utf8')
  expect(csv.trim().split('\n')).toHaveLength(3) // header + both tasks
  expect(csv).toContain(TASK)
  expect(csv).toContain(OPEN_TASK)
})

test('a session survives a reload and a short outage, and ends with logout', async () => {
  await manager.goto('/help')
  const title = manager.getByRole('heading', { level: 1, name: 'Help & Support' })
  await manager.reload()
  await expect(title).toBeVisible()

  // The answer the gateway gives while auth-service is down.
  await manager.route('**/api/auth/refresh', (route) =>
    route.fulfill({ status: 503, json: { status: 503, error: 'SERVICE_UNAVAILABLE', message: 'Please try again shortly.' } }),
  )
  await manager.reload()
  await expect(manager.getByRole('alert')).toContainText("Couldn't restore your session")
  await manager.unroute('**/api/auth/refresh')
  await manager.getByRole('button', { name: 'Try again' }).click()
  await expect(title).toBeVisible()

  const [oldSession] = await manager.context().cookies(new URL('/api/auth/refresh', manager.url()).href)
  expect(oldSession).toMatchObject({ httpOnly: true, sameSite: 'Strict' })
  await manager.getByRole('button', { name: 'Logout' }).click()
  await expect(manager.getByRole('heading', { name: 'Sign in to your account' })).toBeVisible()
  await manager.goto('/projects')
  await expect(manager.getByRole('heading', { name: 'Sign in to your account' })).toBeVisible()

  // Even a copy of the old session cookie no longer works.
  await manager.context().addCookies([oldSession])
  expect((await manager.request.post('/api/auth/refresh')).status()).toBe(401)
})

interface DashboardValues {
  activeProjects: string
  utilization: string
  completionTime: string
  status: string
  priority: string
  openTasksOfEmployee: string
}

async function expectDashboard(page: Page, expected: DashboardValues) {
  const tile = (label: string) => page.getByRole('list', { name: 'Key metrics' }).getByRole('listitem').filter({ hasText: label })
  await expect(tile('Active projects')).toContainText(new RegExp(`^${expected.activeProjects}\\s*Active projects`))
  await expect(tile('Utilization rate')).toContainText(new RegExp(`^${expected.utilization}\\s*Utilization rate`))
  await expect(tile('Average completion time')).toContainText(expected.completionTime.replace(' ', ''))
  await expect(tile('At-risk projects')).toContainText(/^0\s*At-risk projects/)
  await expect(page.getByRole('img', { name: `Task status distribution ${expected.status}` })).toBeVisible()
  await expect(page.getByRole('img', { name: `Open tasks by priority, ${expected.priority}` })).toBeVisible()
  const workload = page.getByRole('table', { name: 'Team workload' }).getByRole('row', { name: EMPLOYEE.fullName })
  await expect(workload.getByRole('cell').nth(1)).toHaveText(expected.openTasksOfEmployee)
}
