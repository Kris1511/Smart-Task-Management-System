import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { downloadAudit, listAudit } from '../../api/admin'
import { ApiError } from '../../api/client'
import { browserTimeZone } from '../../api/dashboard'
import { listProjects } from '../../api/projects'
import type { AuditEntry, Page } from '../../api/types'
import { listUsers } from '../../api/users'
import { testProject } from '../../test/fixtures'
import { saveFile } from '../../utils/saveFile'
import { renderApp, TEST_USERS, testUser } from '../../test/renderApp'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './AuditPage'

vi.mock('../../api/admin', () => ({ listAudit: vi.fn(), downloadAudit: vi.fn(), getSystemStatus: vi.fn() }))
vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../utils/saveFile', () => ({ saveFile: vi.fn() }))
vi.mock('../../api/users', () => ({ listUsers: vi.fn(), createUser: vi.fn(), updateUser: vi.fn(), resetUserPassword: vi.fn() }))

const MEERA = testUser(10, 'Meera Iyer', 'meera@test.local', 'PROJECT_MANAGER')

function entry(id: number, overrides: Partial<AuditEntry>): AuditEntry {
  return {
    id,
    occurredAt: '2026-12-18T09:30:00Z',
    action: 'TASK_CREATED',
    actor: { id: 10, name: 'Meera Iyer' },
    subjectType: 'TASK',
    subjectId: 7,
    subjectName: 'Write report',
    projectId: 3,
    affectedUser: null,
    oldValue: null,
    newValue: null,
    requestId: 'request-0001',
    ...overrides,
  }
}

const ENTRIES: AuditEntry[] = [
  entry(5, { action: 'TASK_STATUS_CHANGED', oldValue: 'TODO', newValue: 'IN_PROGRESS' }),
  entry(4, { action: 'TASK_ASSIGNEE_CHANGED', oldValue: null, newValue: 'Kabir Shah', actor: null }),
  entry(3, {
    action: 'MEMBER_ROLE_CHANGED',
    subjectType: 'PROJECT',
    subjectId: 3,
    subjectName: 'Website',
    affectedUser: { id: 11, name: null },
    oldValue: 'MEMBER',
    newValue: 'MANAGER',
  }),
  entry(2, { action: 'SIGN_IN_FAILED', actor: null, subjectType: 'USER', subjectId: null, subjectName: null, projectId: null }),
  entry(1, { action: 'TASK_DELETED', subjectName: 'Old task' }),
]

function page(content: AuditEntry[], overrides: Partial<Page<AuditEntry>> = {}): Page<AuditEntry> {
  return { content, page: 0, size: 50, totalElements: content.length, totalPages: content.length ? 1 : 0, ...overrides }
}

function lastQuery() {
  return vi.mocked(listAudit).mock.lastCall?.[0]
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listAudit).mockResolvedValue(page(ENTRIES))
  vi.mocked(listProjects).mockResolvedValue({ content: [testProject(3, { name: 'Website' })], page: 0, size: 100, totalElements: 1, totalPages: 1 })
  vi.mocked(listUsers).mockResolvedValue({ content: [MEERA, TEST_USERS.ADMIN], page: 0, size: 100, totalElements: 2, totalPages: 1 })
})

describe('AuditPage', () => {
  it('says who did what to what, in words', async () => {
    renderApp('/admin/audit', 'ADMIN')
    const table = await screen.findByRole('table', { name: 'Audit log' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(5)

    expect(rows[0]).toHaveTextContent('Meera Iyer')
    expect(rows[0]).toHaveTextContent('Status changed')
    expect(rows[0]).toHaveTextContent('To do → In progress')
    expect(within(rows[0]).getByRole('link', { name: 'Write report' })).toHaveAttribute('href', '/tasks/7')
    expect(rows[1]).toHaveTextContent('System')
    expect(rows[1]).toHaveTextContent('none → Kabir Shah')
    expect(rows[2]).toHaveTextContent('Member → Manager')
    expect(rows[2]).toHaveTextContent('User 11') // the name is not known
    expect(within(rows[2]).getByRole('link', { name: 'Website' })).toHaveAttribute('href', '/projects/3')
    expect(rows[3]).toHaveTextContent('Unknown')
    expect(rows[3]).toHaveTextContent('An address without an account')
    // A deleted task cannot be opened.
    expect(rows[4]).toHaveTextContent('Old task')
    expect(within(rows[4]).queryByRole('link')).not.toBeInTheDocument()
  })

  it('filters by date, person, action and subject, and keeps the filters in the address', async () => {
    const { router } = renderApp('/admin/audit?from=2026-12-01&to=2026-12-18', 'ADMIN')
    await screen.findByRole('table', { name: 'Audit log' })
    // Whole days where the user is: the end is the start of the next day.
    expect(lastQuery()).toMatchObject({
      from: new Date(2026, 11, 1).toISOString(),
      to: new Date(2026, 11, 19).toISOString(),
      userId: undefined,
      actions: undefined,
      page: 0,
      size: 50,
    })

    await screen.findByRole('option', { name: 'Meera Iyer' })
    await userEvent.selectOptions(screen.getByLabelText('Person'), 'Meera Iyer')
    await userEvent.selectOptions(screen.getByLabelText('Action'), 'Files: all')
    await userEvent.selectOptions(screen.getByLabelText('About'), 'Projects')
    await waitFor(() =>
      expect(lastQuery()).toMatchObject({
        userId: 10,
        actions: ['FILE_ADDED', 'FILE_REPLACED', 'FILE_DELETED'],
        subjectType: 'PROJECT',
      }),
    )
    expect(router.state.location.search).toContain('user=10')

    await userEvent.selectOptions(screen.getByLabelText('Action'), 'Role changed')
    await waitFor(() => expect(lastQuery()?.actions).toEqual(['USER_ROLE_CHANGED']))
  })

  it('downloads what the filters find', async () => {
    const blob = new Blob(['PK'])
    vi.mocked(downloadAudit)
      .mockResolvedValueOnce({ filename: 'taskflow-audit_2026-12-01.xlsx', blob })
      .mockRejectedValueOnce(new ApiError(400, 'BAD_REQUEST', 'A PDF holds at most 5,000 rows.'))
    renderApp('/admin/audit?from=2026-12-01', 'ADMIN')
    await screen.findByRole('option', { name: 'Website' })
    await userEvent.selectOptions(screen.getByLabelText('Project'), 'Website')
    await waitFor(() => expect(lastQuery()?.projectId).toBe(3))

    await userEvent.click(screen.getByRole('button', { name: 'Download audit log (Excel)' }))
    await waitFor(() => expect(saveFile).toHaveBeenCalledWith(blob, 'taskflow-audit_2026-12-01.xlsx'))
    const filter = expect.objectContaining({ from: new Date(2026, 11, 1).toISOString(), to: undefined, projectId: 3 })
    expect(downloadAudit).toHaveBeenCalledWith('xlsx', filter, browserTimeZone())

    await userEvent.click(screen.getByRole('button', { name: 'Download audit log (PDF)' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('A PDF holds at most 5,000 rows.')
  })

  it('pages through long logs and starts again at the first page when a filter changes', async () => {
    vi.mocked(listAudit).mockResolvedValue(page(ENTRIES, { totalElements: 120, totalPages: 3 }))
    renderApp('/admin/audit', 'ADMIN')
    await userEvent.click(await screen.findByRole('button', { name: 'Next' }))
    await waitFor(() => expect(lastQuery()?.page).toBe(1))
    await userEvent.selectOptions(screen.getByLabelText('About'), 'Tasks')
    await waitFor(() => expect(lastQuery()).toMatchObject({ page: 0, subjectType: 'TASK' }))
  })

  it('offers to clear filters that match nothing', async () => {
    vi.mocked(listAudit).mockResolvedValue(page([]))
    const { router } = renderApp('/admin/audit?type=TASK', 'ADMIN')
    expect(await screen.findByText('No entries match these filters')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Clear filters' }))
    expect(router.state.location.search).toBe('')
    expect(await screen.findByText('No entries yet')).toBeInTheDocument()
  })

  it('shows an error with retry', async () => {
    vi.mocked(listAudit).mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', 'Please try again later.'))
    renderApp('/admin/audit', 'ADMIN')
    expect(await screen.findByText('Please try again later.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('table', { name: 'Audit log' })).toBeInTheDocument()
  })

  it('is closed to everybody but administrators, and so is its menu entry', async () => {
    renderApp('/admin/audit', 'PROJECT_MANAGER')
    expect(await screen.findByText(/don.t have (access|permission)|not allowed|no access/i)).toBeInTheDocument()
    expect(listAudit).not.toHaveBeenCalled()
    expect(screen.queryByRole('link', { name: 'Audit Log' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'System Status' })).not.toBeInTheDocument()
  })
})
