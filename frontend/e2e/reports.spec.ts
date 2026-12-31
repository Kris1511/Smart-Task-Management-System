import { readFile } from 'node:fs/promises'
import { inflateRawSync } from 'node:zlib'
import { expect, test, type Page } from '@playwright/test'
import {
  ADMIN,
  apiAs,
  apiWithToken,
  dateFromToday,
  newAccount,
  signIn,
  watchForProblems,
  type Account,
  type ApiCall,
} from './support.ts'

/*
 * Dashboard widgets, performance figures and report files, through the web app, the gateway and all services. Has accounts
 * and a project of its own, so the manager's figures are exactly those of the four tasks below.
 */
test.describe.configure({ mode: 'serial' })

const MANAGER = newAccount('Vera Planner', 'vera@e2e.test')
const EMPLOYEE = newAccount('Omid Maker', 'omid@e2e.test')
/** A project manager too, but not a member of this project. */
const OUTSIDER = newAccount('Ines Elsewhere', 'ines@e2e.test')

const PROJECT = 'Shop opening'
const PAINT = 'Paint the walls'
const SHELVES = 'Order the shelves'
const FLYERS = 'Print the flyers'
const SIGN = 'Hang the sign'

const REPORTS = ['projects', 'tasks', 'productivity', 'workload', 'time', 'overdue']

let manager: Page
let employee: Page
let admin: Page
let projectId: number

test.beforeAll(async ({ browser }) => {
  const api = (await browser.newContext()).request
  const asAdmin = await apiAs(api, ADMIN)
  const managerId = await create(asAdmin, '/api/users', { ...MANAGER, role: 'PROJECT_MANAGER' })
  const employeeId = await create(asAdmin, '/api/users', { ...EMPLOYEE, role: 'EMPLOYEE' })
  await create(asAdmin, '/api/users', { ...OUTSIDER, role: 'PROJECT_MANAGER' })

  const lead = await apiAs(api, MANAGER)
  projectId = await create(lead, '/api/projects', {
    name: PROJECT,
    status: 'ACTIVE',
    startDate: dateFromToday(-30),
    endDate: dateFromToday(-1),
  })
  await create(lead, `/api/projects/${projectId}/members`, { userId: employeeId, projectRole: 'MEMBER' })
  const task = (title: string, details: object) => create(lead, '/api/tasks', { projectId, title, ...details })
  const paint = await task(PAINT, { assigneeUserId: employeeId, dueAt: endOfDay(1), estimatedMinutes: 60 })
  await task(SHELVES, { assigneeUserId: employeeId, dueAt: endOfDay(-1), priority: 'HIGH' })
  await task(FLYERS, { assigneeUserId: managerId, dueAt: endOfDay(0) })
  await task(SIGN, { dueAt: endOfDay(20) })

  // An hour and a half for an estimate of one hour, and done before it was due.
  const worker = await apiAs(api, EMPLOYEE)
  const started = Date.now() - 3 * 3_600_000
  const time = { startedAt: new Date(started).toISOString(), endedAt: new Date(started + 5_400_000).toISOString(), note: null }
  await create(worker, `/api/tasks/${paint}/time`, time)
  expect((await worker('PATCH', `/api/tasks/${paint}/status`, { status: 'DONE' })).status).toBe(200)

  const open = async (account: Account) => {
    const page = await (await browser.newContext({ timezoneId: ZONE })).newPage()
    await signIn(page, account)
    return page
  }
  manager = await open(MANAGER)
  employee = await open(EMPLOYEE)
  admin = await open(ADMIN)
})

test.afterAll(async () => {
  await Promise.all([manager, employee, admin].map((page) => page?.context().close()))
})

test('the dashboard shows deadlines, trends, workload, risks and effort', async () => {
  await manager.goto('/dashboard')
  const card = (name: string) => manager.getByRole('region', { name })

  await expect(card('My tasks for today').getByRole('listitem')).toHaveText([new RegExp(`${FLYERS}.*${PROJECT}`)])
  await expect(card('Upcoming deadlines')).toContainText('1 task in the next 7 days')
  await expect(card('Upcoming deadlines').getByRole('listitem')).toHaveText([new RegExp(`${FLYERS}.*${MANAGER.fullName}`)])
  await expect(card('Overdue tasks').getByRole('listitem')).toHaveText([new RegExp(`${SHELVES}.*${EMPLOYEE.fullName}.*Overdue`)])

  await expect(card('Weekly productivity')).toContainText('4 created, 1 completed.')
  await expect(card('Monthly completion').getByRole('listitem').last()).toContainText('1 completed, 4 created')

  const levels = manager.getByRole('list', { name: 'People by workload' })
  await expect(levels.getByRole('listitem').filter({ hasText: 'Light' })).toContainText('1 person') // the manager
  await expect(levels.getByRole('listitem').filter({ hasText: 'High load' })).toContainText('1 person') // something is overdue

  // The same project that the key figure counts.
  const atRisk = manager.getByRole('list', { name: 'Key metrics' }).getByRole('listitem').filter({ hasText: 'At-risk projects' })
  await expect(atRisk).toContainText(/^1\s*At-risk projects/)
  const risk = manager.getByRole('table', { name: 'Projects at risk' }).getByRole('row', { name: PROJECT })
  await expect(risk).toContainText('1 overdue task')
  await expect(risk).toContainText('Should have ended')
  await expect(risk).toContainText('25%')

  await expect(card('Estimated and recorded time')).toContainText('1 h 30 min recorded for 1 h estimated: 50% more than estimated')
  await expect(card('Recent audit activity')).toHaveCount(0)

  await employee.goto('/dashboard')
  await expect(employee.getByRole('region', { name: 'My tasks for today' })).toContainText('1 task, 1 overdue')
  await expect(employee.getByRole('region', { name: 'Recent audit activity' })).toHaveCount(0)
})

test('it follows a change at once', async () => {
  await manager.getByRole('region', { name: 'My tasks for today' }).getByRole('link', { name: FLYERS }).click()
  await manager.getByLabel(`Status of ${FLYERS}`).selectOption({ label: 'Done' })
  await expect(manager.getByRole('status').filter({ hasText: 'Status changed to Done.' })).toBeVisible()
  await manager.getByRole('link', { name: 'Dashboard' }).click()
  await expect(manager.getByText('Nothing of yours is due today.')).toBeVisible()
  await expect(manager.getByRole('region', { name: 'Weekly productivity' })).toContainText('4 created, 2 completed.')
})

test('analytics and reports show the same figures', async () => {
  await manager.goto('/analytics?period=7d')
  const tile = (label: string) => manager.getByRole('list', { name: 'Performance' }).getByRole('listitem').filter({ hasText: label })
  await expect(tile('Completed, against the period before')).toContainText('+2')
  await expect(tile('Completed on time')).toContainText('100%')
  await expect(tile('Recorded of the estimated time')).toContainText('150%')

  await manager.goto('/reports?period=7d')
  const table = manager.getByRole('table', { name: 'Employee productivity' })
  // Completed, on time, average days, open, overdue, recorded.
  await expect(table.getByRole('row', { name: EMPLOYEE.fullName })).toContainText(/1100% \(1 of 1\)\d\.\d111 h 30 min/)
  await expect(table.getByRole('row', { name: MANAGER.fullName })).toContainText(/1100% \(1 of 1\)\d\.\d00–/)
})

test('every report downloads as Excel and PDF, with the figures of the dashboard', async () => {
  const today = dateFromToday(0)
  const file = async (name: string, format: 'Excel' | 'PDF') => {
    const [download] = await Promise.all([
      manager.waitForEvent('download'),
      manager.getByRole('button', { name: `Download ${name} (${format})` }).click(),
    ])
    return { name: download.suggestedFilename(), content: await readFile(await download.path()) }
  }
  const excel = async (name: string, kind: string) => {
    const { name: fileName, content } = await file(name, 'Excel')
    expect(fileName).toBe(`taskflow-${kind}_${dateFromToday(-6)}_${today}.xlsx`)
    return sheets(content)
  }

  const projects = await excel('project summary', 'projects')
  expect(projects[0]).toEqual(expect.arrayContaining([['At-risk projects', '1'], ['Open tasks now', '2'], ['Overdue tasks now', '1']]))
  expect(projects[1]).toHaveLength(2)
  expect(projects[1][1][0]).toBe(PROJECT)

  const tasks = await excel('task list', 'tasks')
  expect(tasks[2].slice(1).map((row) => row[0]).sort()).toEqual([SIGN, SHELVES, PAINT, FLYERS].sort())

  const people = await excel('employee productivity', 'productivity')
  expect(people[0]).toContainEqual(['Tasks completed', '2'])
  expect(people[1].find((row) => row[0] === EMPLOYEE.fullName)).toBeDefined()

  const workload = await excel('workload', 'workload')
  expect(workload[1].slice(1).map((row) => [row[0], row[2]])).toEqual([[EMPLOYEE.fullName, 'High'], [MANAGER.fullName, 'Light']])

  const time = await excel('recorded time', 'time')
  expect(time[2][1]).toEqual([EMPLOYEE.fullName, '1', '1.5'])

  const overdue = await excel('overdue tasks', 'overdue')
  expect(overdue[1].slice(1).map((row) => row[0])).toEqual([SHELVES])

  for (const name of ['project summary', 'task list', 'employee productivity', 'workload', 'recorded time', 'overdue tasks']) {
    const { name: fileName, content } = await file(name, 'PDF')
    expect(fileName).toMatch(/^taskflow-[a-z]+_[\d-]+_[\d-]+\.pdf$/)
    expect(content.subarray(0, 5).toString()).toBe('%PDF-')
    expect(content.subarray(-8).toString()).toContain('%%EOF')
  }
  await expect(manager.getByRole('button', { name: /audit history/ })).toHaveCount(0)
})

test('an administrator sees the newest audit entries and downloads what the filters find', async () => {
  // Entries travel to the log in the background, so look again until the last one has arrived.
  const entries = admin.getByRole('list', { name: 'Recent audit activity' }).getByRole('listitem')
  await expect(async () => {
    await admin.goto('/dashboard')
    await expect(entries.filter({ hasText: FLYERS }).filter({ hasText: 'To do → Done' })).toHaveCount(1, { timeout: 5_000 })
  }).toPass({ timeout: 60_000 })
  await expect(entries).toHaveCount(5)

  await admin.getByRole('link', { name: 'Open audit log' }).click()
  const filters = admin.getByRole('group', { name: 'Filters' })
  await filters.getByLabel('Project').selectOption({ label: PROJECT })
  await filters.getByLabel('Action').selectOption({ label: 'Status changed' })
  await expect(admin.getByRole('table', { name: 'Audit log' }).getByRole('row')).toHaveCount(3)
  const [download] = await Promise.all([
    admin.waitForEvent('download'),
    admin.getByRole('button', { name: 'Download audit log (Excel)' }).click(),
  ])
  const [summary, rows] = sheets(await readFile(await download.path()))
  expect(summary).toEqual(expect.arrayContaining([['Project', PROJECT], ['Entries', '2']]))
  expect(rows.slice(1).map((row) => [row[1], row[4], row[6], row[7]])).toEqual([
    [MANAGER.fullName, FLYERS, 'To do', 'Done'],
    [EMPLOYEE.fullName, PAINT, 'To do', 'Done'],
  ])
})

test('nobody gets a report without the right to it', async ({ request }) => {
  const period = `from=${dateFromToday(-6)}&to=${dateFromToday(0)}&tz=UTC`
  const files = REPORTS.flatMap((kind) => [`/api/reports/${kind}.xlsx?${period}`, `/api/reports/${kind}.pdf?${period}`])
  const audit = ['/api/audit/export.xlsx?tz=UTC', '/api/audit/export.pdf?tz=UTC']

  const [worker, outsider, anonymous] = [await apiAs(request, EMPLOYEE), await apiAs(request, OUTSIDER), apiWithToken(request, null)]
  for (const path of [...files, `/api/reports/productivity?${period}`, ...audit]) {
    expect.soft((await worker('GET', path)).status, `employee: ${path}`).toBe(403)
    expect.soft((await anonymous('GET', path)).status, `no session: ${path}`).toBe(401)
  }
  expect.soft((await anonymous('GET', '/api/dashboard/insights')).status).toBe(401)
  for (const path of audit) expect.soft((await outsider('GET', path)).status, `manager: ${path}`).toBe(403)

  // Another project's manager: refused for this project, and it is in none of the unfiltered answers.
  for (const path of files) expect.soft((await outsider('GET', `${path}&projectId=${projectId}`)).status, path).toBe(404)
  for (const path of ['/api/dashboard/insights', `/api/reports/productivity?${period}`]) {
    const { status, text } = await outsider('GET', path)
    expect.soft(status, path).toBe(200)
    for (const secret of [PROJECT, SHELVES, EMPLOYEE.fullName]) expect.soft(text, path).not.toContain(secret)
  }
})

test('the pages with charts fit a phone and open without errors', async () => {
  const problems = watchForProblems(manager)
  await manager.setViewportSize({ width: 375, height: 800 })
  for (const [path, region] of [
    ['/dashboard', 'Estimated and recorded time'],
    ['/analytics', 'Performance'],
    ['/reports', 'Employee productivity'],
  ]) {
    await manager.goto(path)
    await expect(manager.getByRole('region', { name: region })).toBeVisible()
    const tooWide = await manager.locator('html').evaluate((html) => html.scrollWidth - html.clientWidth)
    expect.soft(tooWide, `${path} scrolls sideways`).toBe(0)
  }
  expect(problems).toEqual([])
})

// --- helpers ----------------------------------------------------------------

/** The browsers count days like the tests, which use the time zone of this computer. */
const ZONE = Intl.DateTimeFormat().resolvedOptions().timeZone

/** The last second of the day, as the web app stores due dates. */
function endOfDay(days: number): string {
  return new Date(`${dateFromToday(days)}T23:59:59`).toISOString()
}

async function create(call: ApiCall, path: string, data: unknown): Promise<number> {
  const { status, text } = await call('POST', path, data)
  expect(status, `${path}: ${text}`).toBe(201)
  return (JSON.parse(text) as { id: number }).id
}

/** The rows of every sheet of an Excel file: a ZIP archive of XML files, with the texts written into the cells. */
function sheets(xlsx: Buffer): string[][][] {
  const text = (xml: string) =>
    xml.replace(/<[^>]+>/g, '').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&amp;/g, '&')
  return [...zipEntries(xlsx)]
    .filter(([name]) => /^xl\/worksheets\/sheet\d+\.xml$/.test(name))
    .sort(([a], [b]) => a.localeCompare(b, 'en', { numeric: true }))
    .map(([, xml]) =>
      [...xml.matchAll(/<row[^>]*>(.*?)<\/row>/gs)].map(([, row]) => {
        // Empty cells are left out of the file, so every cell goes where its name ("C7") says.
        const cells: string[] = []
        for (const [, column, content] of row.matchAll(/<c r="([A-Z])\d+"[^>]*?(?:\/>|>(.*?)<\/c>)/gs)) {
          cells[column.charCodeAt(0) - 65] = text(content ?? '')
        }
        return Array.from(cells, (cell) => cell ?? '')
      }),
    )
}

/** Reads the archive's list of files, which is at its end. */
function zipEntries(zip: Buffer): Map<string, string> {
  const end = zip.lastIndexOf(Buffer.from('PK\x05\x06', 'latin1'))
  const files = new Map<string, string>()
  let at = zip.readUInt32LE(end + 16)
  for (let i = 0; i < zip.readUInt16LE(end + 10); i++) {
    const [size, name, extra, comment] = [zip.readUInt32LE(at + 20), zip.readUInt16LE(at + 28), zip.readUInt16LE(at + 30), zip.readUInt16LE(at + 32)]
    const header = zip.readUInt32LE(at + 42)
    const start = header + 30 + zip.readUInt16LE(header + 26) + zip.readUInt16LE(header + 28)
    files.set(zip.toString('utf8', at + 46, at + 46 + name), inflateRawSync(zip.subarray(start, start + size)).toString('utf8'))
    at += 46 + name + extra + comment
  }
  return files
}
