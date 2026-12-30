import { expect, test, type Locator, type Page } from '@playwright/test'
import {
  ADMIN,
  apiAs,
  apiWithToken,
  dateFromToday,
  dialog,
  expectNotice,
  newAccount,
  signIn,
  watchForProblems,
  type Account,
  type ApiCall,
} from './support.ts'

/*
 * Board, dependencies, recurring tasks and time tracking, through the web app, the gateway and all services.
 * Runs after workflow.spec.ts, with accounts and a project of its own, so neither depends on the other's numbers.
 */
test.describe.configure({ mode: 'serial' })

const MANAGER = newAccount('Nadia Lead', 'nadia@e2e.test')
const EMPLOYEE = newAccount('Tom Builder', 'tom@e2e.test')
/** A project manager too, but not a member of this project. */
const OUTSIDER = newAccount('Rosa Elsewhere', 'rosa@e2e.test')

const PROJECT = 'Mobile app'
const DESIGN = 'Draw the screens'
const BUILD = 'Build the screens'
const PUBLISH = 'Publish the app'
const WEEKLY = 'Weekly status mail'

let manager: Page
let employee: Page
let outsider: Page
let projectId: number
let design: number
let build: number
let publish: number
let weekly: number

test.beforeAll(async ({ browser }) => {
  const api = (await browser.newContext()).request
  const admin = await apiAs(api, ADMIN)
  const create = async (call: ApiCall, path: string, data: unknown) => {
    const { status, text } = await call('POST', path, data)
    expect(status, `${path}: ${text}`).toBe(201)
    return (JSON.parse(text) as { id: number }).id
  }
  await create(admin, '/api/users', { ...MANAGER, role: 'PROJECT_MANAGER' })
  const employeeId = await create(admin, '/api/users', { ...EMPLOYEE, role: 'EMPLOYEE' })
  await create(admin, '/api/users', { ...OUTSIDER, role: 'PROJECT_MANAGER' })

  const lead = await apiAs(api, MANAGER)
  projectId = await create(lead, '/api/projects', { name: PROJECT })
  const added = await lead('POST', `/api/projects/${projectId}/members`, { userId: employeeId, projectRole: 'MEMBER' })
  expect(added.status, added.text).toBe(201)
  design = await create(lead, '/api/tasks', { projectId, title: DESIGN })
  build = await create(lead, '/api/tasks', { projectId, title: BUILD, assigneeUserId: employeeId, estimatedMinutes: 60 })
  publish = await create(lead, '/api/tasks', { projectId, title: PUBLISH })

  const open = async (account: Account) => {
    const page = await (await browser.newContext()).newPage()
    await signIn(page, account)
    return page
  }
  manager = await open(MANAGER)
  employee = await open(EMPLOYEE)
  outsider = await open(OUTSIDER)
})

test.afterAll(async () => {
  await Promise.all([manager, employee, outsider].map((page) => page?.context().close()))
})

test('a card is dragged to another column, and stays there', async () => {
  await openBoard(manager)
  await expect(column(manager, 'To do')).toHaveAccessibleName('To do (3)')

  await drag(manager, DESIGN, 'In progress')
  await expectNotice(manager, `“${DESIGN}” moved to In progress.`)
  await expect(card(column(manager, 'In progress'), DESIGN)).toBeVisible()
  await expect(column(manager, 'To do')).toHaveAccessibleName('To do (2)')

  await manager.reload()
  await expect(card(column(manager, 'In progress'), DESIGN)).toBeVisible()

  // Tom sees the same board, but can only move the task that is his.
  await openBoard(employee)
  await expect(card(column(employee, 'In progress'), DESIGN)).toBeVisible()
  await drag(employee, DESIGN, 'In review')
  await expect(column(employee, 'In review')).toHaveAccessibleName('In review (0)')
  await drag(employee, BUILD, 'In progress')
  await expectNotice(employee, `“${BUILD}” moved to In progress.`)
  await expect(column(employee, 'In progress')).toHaveAccessibleName('In progress (2)')
})

test('a task waits for another one and cannot be done before it', async () => {
  const waitFor = async (taskId: number, title: string) => {
    await manager.goto(`/tasks/${taskId}`)
    await manager.getByRole('region', { name: 'Dependencies' }).getByRole('button', { name: 'Add' }).click()
    await dialog(manager, 'Wait for another task').getByRole('list', { name: 'Tasks' }).getByRole('button', { name: title }).click()
  }
  const waitsFor = (page: Page) => page.getByRole('region', { name: 'Dependencies' }).getByRole('list', { name: 'Waits for' })

  await waitFor(build, DESIGN)
  await expect(waitsFor(manager).getByRole('link', { name: DESIGN })).toBeVisible()
  await waitFor(publish, BUILD)
  await expect(waitsFor(manager).getByRole('link', { name: BUILD })).toBeVisible()

  // Draw → build → publish → draw would never end.
  await waitFor(design, PUBLISH)
  const choice = dialog(manager, 'Wait for another task')
  await expect(choice.getByRole('alert')).toContainText('They would wait for each other forever.')
  await choice.getByRole('button', { name: 'Cancel' }).click()

  await employee.goto(`/tasks/${build}`)
  await expect(waitsFor(employee).getByRole('link', { name: DESIGN })).toBeVisible()
  await expect(employee.getByRole('region', { name: 'Dependencies' }).getByRole('button')).toHaveCount(0)
  await employee.getByLabel(`Status of ${BUILD}`).selectOption({ label: 'Done' })
  await expect(employee.getByRole('alert')).toHaveText(`This task cannot be done yet: it waits for “${DESIGN}”.`)
  await expect(employee.getByLabel(`Status of ${BUILD}`)).toHaveValue('IN_PROGRESS')

  await manager.goto(`/tasks/${design}`)
  await manager.getByLabel(`Status of ${DESIGN}`).selectOption({ label: 'Done' })
  await expectNotice(manager, 'Status changed to Done.')
  await employee.reload()
  await employee.getByLabel(`Status of ${BUILD}`).selectOption({ label: 'In review' })
  await expectNotice(employee, 'Status changed to In review.')
})

test('a manager can complete a waiting task anyway, and the history says so', async () => {
  await openBoard(manager)
  await expect(card(manager, PUBLISH)).toContainText('Waits for 1 task')

  await drag(manager, PUBLISH, 'Done')
  const question = dialog(manager, 'Complete it anyway?')
  await expect(question).toContainText(`it waits for “${BUILD}”`)
  await question.getByRole('button', { name: 'Cancel' }).click()
  await expect(card(column(manager, 'To do'), PUBLISH)).toBeVisible()

  await drag(manager, PUBLISH, 'Done')
  await question.getByRole('button', { name: 'Complete anyway' }).click()
  await expectNotice(manager, `“${PUBLISH}” moved to Done.`)
  await expect(card(column(manager, 'Done'), PUBLISH)).toBeVisible()

  await manager.goto(`/tasks/${publish}`)
  const history = manager.getByRole('region', { name: 'History' }).getByRole('listitem')
  await expect(history.filter({ hasText: `${MANAGER.fullName} completed it although it was waiting for: ${BUILD}` })).toHaveCount(1)
})

test('a recurring task creates its first task at once, and can be paused', async ({ request }) => {
  await manager.goto('/tasks/recurring')
  await expect(manager.getByText('No recurring tasks yet')).toBeVisible()
  await manager.getByRole('button', { name: 'New recurring task' }).click()
  const form = dialog(manager, 'New recurring task')
  await form.getByLabel('Project').selectOption({ label: PROJECT })
  await form.getByLabel('Title').fill(WEEKLY)
  await form.getByLabel('Repeats').selectOption({ label: 'Every week' })
  await form.getByLabel('First date').fill(dateFromToday(0))
  await form.getByLabel('Assignee').selectOption({ label: EMPLOYEE.fullName })
  await form.getByRole('button', { name: 'Create recurring task' }).click()
  await expectNotice(manager, `“${WEEKLY}” was created. Next due date:`)
  const rule = manager.getByRole('table', { name: 'Recurring tasks' }).getByRole('row', { name: WEEKLY })
  await expect(rule).toContainText(/Every week on \w+day/)

  // Today's task exists already; the one of next week does not.
  await employee.goto('/tasks/my')
  const mine = employee.getByRole('table', { name: 'My tasks' }).getByRole('row', { name: WEEKLY })
  await expect(mine).toHaveCount(1)
  await expect(mine.getByText('Recurring task', { exact: true })).toHaveCount(1)
  await employee.goto('/tasks/recurring')
  await expect(employee.getByRole('row', { name: WEEKLY })).toBeVisible()
  await expect(employee.getByRole('button', { name: `Pause ${WEEKLY}` })).toHaveCount(0)

  await manager.getByRole('button', { name: `Pause ${WEEKLY}` }).click()
  await expect(rule.getByText('Paused', { exact: true })).toBeVisible()
  await manager.getByRole('button', { name: `Resume ${WEEKLY}` }).click()
  await expect(rule.getByText('Active', { exact: true })).toBeVisible()

  const api = await apiAs(request, MANAGER)
  const rules = JSON.parse((await api('GET', `/api/tasks/recurring?projectId=${projectId}`)).text) as { content: { id: number; nextDate: string }[] }
  weekly = rules.content[0].id
  expect(rules.content[0].nextDate, 'pausing does not repeat today').toBe(dateFromToday(7))
})

test('time is recorded with the timer and by hand, and the manager sees it in the report', async () => {
  await employee.goto(`/tasks/${build}`)
  const time = employee.getByRole('region', { name: 'Time', exact: true })
  await time.getByRole('button', { name: 'Start timer' }).click()
  const running = employee.getByRole('banner').getByRole('group', { name: 'Running timer' })
  await expect(running).toBeVisible()
  await employee.goto('/tasks') // it follows the person to every page
  await expect(running.getByText(/^0:0\d:[0-5]\d$/)).toBeVisible()
  await expect(running.getByText(/^0:0\d:(?!00)[0-5]\d$/), 'the clock is running').toBeVisible()
  await running.getByRole('button', { name: 'Stop the timer' }).click()
  await expectNotice(employee, `recorded on “${BUILD}”.`)
  await expect(running).toHaveCount(0)

  const addTime = async (from: string, to: string) => {
    await time.getByRole('button', { name: 'Add time' }).click()
    const form = dialog(employee, 'Add time')
    await form.getByLabel('Started').fill(`${dateFromToday(-1)}T${from}`)
    await form.getByLabel('Stopped').fill(`${dateFromToday(-1)}T${to}`)
    await form.getByLabel('Note').fill('First version')
    await form.getByRole('button', { name: 'Add time' }).click()
    return form
  }
  await employee.goto(`/tasks/${build}`)
  await expect(await addTime('12:00', '13:30')).toHaveCount(0)
  await expect(time.getByRole('list', { name: 'Time entries' }).getByRole('listitem')).toHaveCount(2)
  await expect(time).toContainText('of 1 h estimated')
  await expect(time).toContainText(/3[0-2] min over the estimate/)

  const overlapping = await addTime('13:00', '14:00')
  await expect(overlapping.getByRole('alert')).toContainText('Your entries cannot overlap.')
  await overlapping.getByRole('button', { name: 'Cancel' }).click()

  await employee.goto(`/tasks/time?week=${dateFromToday(-1)}`)
  await expect(employee.getByRole('listitem').filter({ hasText: 'First version' })).toContainText('1 h 30 min')

  await manager.goto('/reports')
  const report = manager.getByRole('region', { name: 'Recorded time' })
  const total = /1 h 3[0-2] min/ // 90 minutes by hand and the seconds of the timer
  await expect(report.getByRole('table', { name: 'Time by project' }).getByRole('row', { name: PROJECT })).toContainText(total)
  await expect(report.getByRole('table', { name: 'Time by person' }).getByRole('row', { name: EMPLOYEE.fullName })).toContainText(total)
  await expect(report.getByRole('table', { name: 'Time by task' }).getByRole('row', { name: BUILD })).toContainText(/3[0-2] min over/)
})

test('people without the right are refused, whatever they send', async ({ request }) => {
  const own = await apiAs(request, EMPLOYEE)
  const entries = JSON.parse((await own('GET', `/api/tasks/${build}/time`)).text) as { entries: { id: number }[] }
  const entry = `/api/tasks/time/${entries.entries[0].id}`
  const period = { startedAt: '2026-12-01T09:00:00Z', endedAt: '2026-12-01T10:00:00Z', note: null }
  const rule = { projectId, title: 'Smuggled in', frequency: 'DAILY', startDate: dateFromToday(1), timeZone: 'Europe/London' }

  await test.step('someone who is not in the project', async () => {
    const api = await apiAs(request, OUTSIDER)
    const refused: Array<[string, string, unknown?]> = [
      ['GET', `/api/tasks/${build}/dependencies`],
      ['POST', `/api/tasks/${build}/dependencies`, { predecessorTaskId: publish }],
      ['DELETE', `/api/tasks/${build}/dependencies/${design}`],
      ['PATCH', `/api/tasks/${build}/status`, { status: 'DONE', overrideDependencies: true }],
      ['GET', `/api/tasks/recurring?projectId=${projectId}`],
      ['GET', `/api/tasks/recurring/${weekly}`],
      ['POST', '/api/tasks/recurring', rule],
      ['PUT', `/api/tasks/recurring/${weekly}`, rule],
      ['POST', `/api/tasks/recurring/${weekly}/pause`],
      ['POST', `/api/tasks/recurring/${weekly}/resume`],
      ['POST', `/api/tasks/recurring/${weekly}/end`],
      ['GET', `/api/tasks/${build}/time`],
      ['POST', `/api/tasks/${build}/time`, period],
      ['POST', `/api/tasks/${build}/timer`],
      ['PUT', entry, period],
      ['DELETE', entry],
      ['GET', `/api/reports/time?projectId=${projectId}`],
    ]
    for (const [method, path, body] of refused) {
      expect.soft((await api(method, path, body)).status, `${method} ${path}`).toBe(404)
    }
    for (const path of ['tasks/recurring', 'reports/time', 'tasks']) {
      const { status, text } = await api('GET', `/api/${path}`)
      expect.soft(status, path).toBe(200)
      for (const secret of [PROJECT, BUILD, WEEKLY, EMPLOYEE.fullName]) {
        expect.soft(text, `${path} must not mention "${secret}"`).not.toContain(secret)
      }
    }
    await outsider.goto('/tasks/recurring')
    await expect(outsider.getByText('No recurring tasks yet')).toBeVisible()
  })

  await test.step('a member without the role', async () => {
    const refused: Array<[string, string, unknown?]> = [
      ['POST', `/api/tasks/${build}/dependencies`, { predecessorTaskId: publish }],
      ['DELETE', `/api/tasks/${build}/dependencies/${design}`],
      ['POST', '/api/tasks/recurring', rule],
      ['PUT', `/api/tasks/recurring/${weekly}`, rule],
      ['POST', `/api/tasks/recurring/${weekly}/pause`],
      ['POST', `/api/tasks/recurring/${weekly}/end`],
      ['POST', `/api/tasks/${design}/time`, period], // not the assignee
      ['POST', `/api/tasks/${design}/timer`],
      ['GET', '/api/reports/time'],
    ]
    for (const [method, path, body] of refused) {
      expect.soft((await own(method, path, body)).status, `${method} ${path}`).toBe(403)
    }
  })

  await test.step('someone without a session', async () => {
    const anonymous = apiWithToken(request, null)
    for (const path of ['tasks/recurring', 'tasks/timer', `tasks/${build}/time`, `tasks/${build}/dependencies`, 'reports/time']) {
      expect.soft((await anonymous('GET', `/api/${path}`)).status, path).toBe(401)
    }
  })

  await test.step('nothing was changed by the attempts', async () => {
    const lead = await apiAs(request, MANAGER)
    const after = JSON.parse((await lead('GET', `/api/tasks/${build}/time`)).text) as { entries: unknown[] }
    expect(after.entries).toHaveLength(2)
    expect(JSON.parse((await lead('GET', `/api/tasks/${build}`)).text)).toMatchObject({ status: 'IN_REVIEW' })
    expect(JSON.parse((await lead('GET', `/api/tasks/recurring/${weekly}`)).text)).toMatchObject({ title: WEEKLY, status: 'ACTIVE' })
  })
})

test('ending a recurring task keeps the task it created', async () => {
  await manager.goto('/tasks/recurring')
  await manager.getByRole('button', { name: `End ${WEEKLY}` }).click()
  await dialog(manager, `End “${WEEKLY}”?`).getByRole('button', { name: 'End it' }).click()
  await expectNotice(manager, `“${WEEKLY}” has ended.`)
  await expect(manager.getByText('No recurring tasks yet')).toBeVisible()
  await manager.goto(`/tasks?projectId=${projectId}`)
  await expect(manager.getByRole('table', { name: 'Tasks' }).getByRole('row', { name: WEEKLY })).toHaveCount(1)
})

test('the task screens open without errors for every role', async () => {
  for (const page of [manager, employee, outsider]) {
    await page.goto('/tasks')
    const problems = watchForProblems(page)
    const tabs = page.getByRole('navigation', { name: 'Task lists' })
    for (const [tab, heading] of [['My tasks', 'My tasks'], ['Recurring', 'Recurring tasks'], ['My time', 'My time'], ['All tasks', 'Tasks']]) {
      await tabs.getByRole('link', { name: tab, exact: true }).click()
      await expect(page.getByRole('heading', { level: 1, name: heading, exact: true })).toBeVisible()
      await expect(page.getByText(/^Loading .*…$/)).toHaveCount(0)
      await expect(page.getByRole('alert')).toHaveCount(0)
    }
    expect(problems).toEqual([])
  }
})

async function openBoard(page: Page) {
  await page.goto(`/tasks?projectId=${projectId}&view=board`)
  await expect(column(page, 'To do')).toBeVisible()
}

/** A board column; its name ends with the number of cards. */
function column(page: Page, status: string): Locator {
  return page.getByRole('region', { name: new RegExp(`^${status} \\(\\d+\\)$`) })
}

function card(within: Page | Locator, title: string): Locator {
  return within.getByRole('listitem').filter({ hasText: title })
}

/**
 * With real mouse movements. Holds the card at its edge, where neither the link nor the status menu is in the way. The page
 * must not scroll between pressing the button and the first movement, because the browser then takes whatever has come under
 * the pointer. `dragTo` and a second `hover` on the card can both do that.
 */
async function drag(page: Page, title: string, status: string) {
  const source = card(page, title)
  await source.hover({ position: { x: 6, y: 6 } })
  const { x, y } = (await source.boundingBox())!
  await page.mouse.down()
  await page.mouse.move(x + 26, y + 12, { steps: 3 })
  await column(page, status).hover()
  await column(page, status).hover() // the second movement inside the column, as with a real mouse
  await page.mouse.up()
}
