import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import type { Page, SignInRecord, User } from '../../api/types'
import { createUser, disableUserTwoFactor, listUsers, listUserSignIns, resetUserPassword, updateUser } from '../../api/users'
import { renderApp, TEST_USERS, testUser } from '../../test/renderApp'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './UsersPage'

vi.mock('../../api/users', () => ({
  listUsers: vi.fn(),
  createUser: vi.fn(),
  updateUser: vi.fn(),
  resetUserPassword: vi.fn(),
  disableUserTwoFactor: vi.fn(),
  listUserSignIns: vi.fn(),
}))

const ADMIN = TEST_USERS.ADMIN
const MEERA = testUser(10, 'Meera Iyer', 'meera@test.local', 'PROJECT_MANAGER', { jobTitle: 'Delivery lead' })
const KABIR = testUser(11, 'Kabir Shah', 'kabir@test.local', 'EMPLOYEE', { active: false })

function page(content: User[], overrides: Partial<Page<User>> = {}): Page<User> {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: content.length ? 1 : 0, ...overrides }
}

async function openPage() {
  renderApp('/admin/users', 'ADMIN')
  return screen.findByRole('table', { name: /user accounts/i })
}

function row(name: string) {
  return screen.getByRole('row', { name: new RegExp(name, 'i') })
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listUsers).mockResolvedValue(page([ADMIN, MEERA, KABIR]))
})

describe('UsersPage — list', () => {
  it('shows users with role, status and job title, and marks the current admin', async () => {
    const table = await openPage()

    expect(within(table).getAllByRole('row')).toHaveLength(4) // header + 3
    expect(within(row('Meera Iyer')).getByText('Project Manager')).toBeInTheDocument()
    expect(within(row('Meera Iyer')).getByText('Delivery lead')).toBeInTheDocument()
    expect(within(row('Meera Iyer')).getByText('Active')).toBeInTheDocument()
    expect(within(row('Kabir Shah')).getByText('Inactive')).toBeInTheDocument()
    expect(within(row('Test Admin')).getByText('(you)')).toBeInTheDocument()
    expect(listUsers).toHaveBeenCalledWith({ page: 0, size: 20, sort: 'fullName,asc' })
  })

  it('shows a loading state, then an error with retry', async () => {
    vi.mocked(listUsers).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'The server encountered an error.'))
    renderApp('/admin/users', 'ADMIN')

    expect(screen.getByText(/loading users/i)).toBeInTheDocument()
    expect(await screen.findByText(/could not load users/i)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('table', { name: /user accounts/i })).toBeInTheDocument()
  })

  it('sends search and filters to the server and offers to clear them when nothing matches', async () => {
    await openPage()
    vi.mocked(listUsers).mockResolvedValue(page([]))

    await userEvent.type(screen.getByRole('searchbox', { name: /search users/i }), 'zz')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /role/i }), 'EMPLOYEE')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /status/i }), 'inactive')

    await waitFor(() =>
      expect(listUsers).toHaveBeenLastCalledWith({ q: 'zz', role: 'EMPLOYEE', active: false, page: 0, size: 20, sort: 'fullName,asc' }),
    )
    expect(await screen.findByText(/no users match these filters/i)).toBeInTheDocument()

    vi.mocked(listUsers).mockResolvedValue(page([ADMIN]))
    await userEvent.click(screen.getByRole('button', { name: /clear filters/i }))
    await waitFor(() => expect(listUsers).toHaveBeenLastCalledWith({ page: 0, size: 20, sort: 'fullName,asc' }))
  })

  it('pages through results', async () => {
    vi.mocked(listUsers).mockResolvedValue(page([ADMIN, MEERA], { totalElements: 45, totalPages: 3 }))
    await openPage()

    expect(screen.getByText('1–20')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /previous/i })).toBeDisabled()
    await userEvent.click(screen.getByRole('button', { name: /next/i }))

    await waitFor(() => expect(listUsers).toHaveBeenLastCalledWith(expect.objectContaining({ page: 1 })))
  })
})

describe('UsersPage — create', () => {
  async function openCreateDialog() {
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: /add user/i }))
    return screen.getByRole('dialog', { name: /add user/i })
  }

  it('validates on the client before calling the API', async () => {
    const dialog = await openCreateDialog()

    await userEvent.type(within(dialog).getByLabelText(/email/i), 'not-an-email')
    await userEvent.type(within(dialog).getByLabelText(/initial password/i), 'onlyletters')
    await userEvent.click(within(dialog).getByRole('button', { name: /create user/i }))

    expect(within(dialog).getByText('Full name is required.')).toBeInTheDocument()
    expect(within(dialog).getByText('Enter a valid email address.')).toBeInTheDocument()
    expect(within(dialog).getByText('Password must mix letters with numbers or symbols.')).toBeInTheDocument()
    expect(within(dialog).getByText('Choose a role.')).toBeInTheDocument()
    expect(createUser).not.toHaveBeenCalled()
  })

  it('creates a user and confirms it', async () => {
    vi.mocked(createUser).mockResolvedValue(testUser(12, 'Anu Rao', 'anu@test.local', 'EMPLOYEE'))
    const dialog = await openCreateDialog()

    await userEvent.type(within(dialog).getByLabelText(/full name/i), '  Anu Rao ')
    await userEvent.type(within(dialog).getByLabelText(/email/i), 'anu@test.local')
    await userEvent.type(within(dialog).getByLabelText(/initial password/i), 'Strong-Pass-1')
    await userEvent.selectOptions(within(dialog).getByLabelText(/role/i), 'EMPLOYEE')
    await userEvent.click(within(dialog).getByRole('button', { name: /create user/i }))

    expect(createUser).toHaveBeenCalledWith(
      { fullName: 'Anu Rao', email: 'anu@test.local', password: 'Strong-Pass-1', role: 'EMPLOYEE', jobTitle: undefined },
      expect.anything(),
    )
    expect(await screen.findByRole('status')).toHaveTextContent('Anu Rao was added as Employee.')
    expect(screen.queryByRole('dialog', { name: /add user/i })).not.toBeInTheDocument()
  })

  it('shows a duplicate email next to the email field', async () => {
    vi.mocked(createUser).mockRejectedValue(new ApiError(409, 'CONFLICT', 'A user with this email already exists.'))
    const dialog = await openCreateDialog()

    await userEvent.type(within(dialog).getByLabelText(/full name/i), 'Meera Again')
    await userEvent.type(within(dialog).getByLabelText(/email/i), 'meera@test.local')
    await userEvent.type(within(dialog).getByLabelText(/initial password/i), 'Strong-Pass-1')
    await userEvent.selectOptions(within(dialog).getByLabelText(/role/i), 'EMPLOYEE')
    await userEvent.click(within(dialog).getByRole('button', { name: /create user/i }))

    expect(await within(dialog).findByText('A user with this email already exists.')).toBeInTheDocument()
    expect(within(dialog).getByLabelText(/email/i)).toHaveAttribute('aria-invalid', 'true')
  })
})

describe('UsersPage — edit and reset password', () => {
  it('sends only changed fields', async () => {
    vi.mocked(updateUser).mockResolvedValue({ ...MEERA, jobTitle: 'Head of delivery' })
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: 'Edit Meera Iyer' }))
    const dialog = screen.getByRole('dialog', { name: /edit meera iyer/i })

    const jobTitle = within(dialog).getByLabelText(/job title/i)
    await userEvent.clear(jobTitle)
    await userEvent.type(jobTitle, 'Head of delivery')
    await userEvent.click(within(dialog).getByRole('button', { name: /save changes/i }))

    expect(updateUser).toHaveBeenCalledWith(10, { jobTitle: 'Head of delivery' })
    expect(await screen.findByRole('status')).toHaveTextContent('Changes to Meera Iyer were saved.')
  })

  it('asks for confirmation before deactivating an account', async () => {
    vi.mocked(updateUser).mockResolvedValue({ ...MEERA, active: false })
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: 'Edit Meera Iyer' }))
    const dialog = screen.getByRole('dialog', { name: /edit meera iyer/i })

    await userEvent.selectOptions(within(dialog).getByLabelText(/status/i), 'false')
    expect(within(dialog).getByText(/signs this person out/i)).toBeInTheDocument()
    await userEvent.click(within(dialog).getByRole('button', { name: /save changes/i }))

    expect(updateUser).not.toHaveBeenCalled()
    const confirm = screen.getByRole('dialog', { name: /deactivate meera iyer/i })
    await userEvent.click(within(confirm).getByRole('button', { name: /^deactivate$/i }))

    expect(updateUser).toHaveBeenCalledWith(10, { active: false })
  })

  it('prevents admins from changing their own role or status', async () => {
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: 'Edit Test Admin' }))
    const dialog = screen.getByRole('dialog', { name: /edit test admin/i })

    expect(within(dialog).getByLabelText(/role/i)).toBeDisabled()
    expect(within(dialog).getByLabelText(/status/i)).toBeDisabled()
    expect(within(dialog).getByText('You cannot change your own role.')).toBeInTheDocument()
  })

  it('shows server rejections inside the dialog', async () => {
    vi.mocked(updateUser).mockRejectedValue(new ApiError(400, 'BAD_REQUEST', 'You cannot change your own role.'))
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: 'Edit Meera Iyer' }))
    const dialog = screen.getByRole('dialog', { name: /edit meera iyer/i })

    await userEvent.selectOptions(within(dialog).getByLabelText(/role/i), 'ADMIN')
    await userEvent.click(within(dialog).getByRole('button', { name: /save changes/i }))

    expect(await within(dialog).findByRole('alert')).toHaveTextContent('You cannot change your own role.')
  })

  it('resets a password after both entries match', async () => {
    vi.mocked(resetUserPassword).mockResolvedValue(undefined)
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: 'Reset password for Kabir Shah' }))
    const dialog = screen.getByRole('dialog', { name: /reset password/i })

    await userEvent.type(within(dialog).getByLabelText(/^new password/i), 'Fresh-Pass-22')
    await userEvent.type(within(dialog).getByLabelText(/confirm new password/i), 'Fresh-Pass-23')
    await userEvent.click(within(dialog).getByRole('button', { name: /reset password/i }))
    expect(within(dialog).getByText('Passwords do not match.')).toBeInTheDocument()
    expect(resetUserPassword).not.toHaveBeenCalled()

    await userEvent.clear(within(dialog).getByLabelText(/confirm new password/i))
    await userEvent.type(within(dialog).getByLabelText(/confirm new password/i), 'Fresh-Pass-22')
    await userEvent.click(within(dialog).getByRole('button', { name: /reset password/i }))

    expect(resetUserPassword).toHaveBeenCalledWith(11, 'Fresh-Pass-22')
    expect(await screen.findByRole('status')).toHaveTextContent('The password for Kabir Shah was reset.')
  })
})

describe('UsersPage — sign-in', () => {
  const PROTECTED = { ...MEERA, twoFactorEnabled: true }

  it('turns off two-factor sign-in after a confirmation, only where it is on', async () => {
    vi.mocked(listUsers).mockResolvedValue(page([ADMIN, PROTECTED, KABIR]))
    vi.mocked(disableUserTwoFactor).mockResolvedValue(MEERA)
    await openPage()
    expect(within(row('Meera Iyer')).getByText('Two-factor')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /two-factor sign-in for kabir/i })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Turn off two-factor sign-in for Meera Iyer' }))
    const dialog = screen.getByRole('dialog', { name: /turn off two-factor/i })
    expect(dialog).toHaveTextContent('Meera Iyer can then sign in with the password alone')
    expect(disableUserTwoFactor).not.toHaveBeenCalled()
    await userEvent.click(within(dialog).getByRole('button', { name: 'Turn off' }))

    expect(await screen.findByText('Two-factor sign-in was turned off for Meera Iyer.')).toBeInTheDocument()
    expect(disableUserTwoFactor).toHaveBeenCalledWith(10)
  })

  it('stays open and says why if that fails', async () => {
    vi.mocked(listUsers).mockResolvedValue(page([PROTECTED]))
    vi.mocked(disableUserTwoFactor).mockRejectedValue(new ApiError(503, 'SERVICE_UNAVAILABLE', 'Try again shortly.'))
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: /turn off two-factor/i }))
    await userEvent.click(screen.getByRole('button', { name: 'Turn off' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Try again shortly.')
  })

  it('shows the sign-in history of an account', async () => {
    const attempt: SignInRecord = {
      id: 5,
      occurredAt: '2026-12-30T08:00:00Z',
      result: 'WRONG_PASSWORD',
      ipAddress: '203.0.113.7',
      device: null,
      endedAt: null,
      endReason: null,
      current: false,
    }
    vi.mocked(listUserSignIns).mockResolvedValue({ content: [attempt], page: 0, size: 10, totalElements: 1, totalPages: 1 })
    await openPage()
    await userEvent.click(screen.getByRole('button', { name: 'Sign-in history of Kabir Shah' }))

    const dialog = screen.getByRole('dialog', { name: 'Sign-in history' })
    expect(await within(dialog).findByText('Wrong password')).toBeInTheDocument()
    expect(dialog).toHaveTextContent('Unknown device · 203.0.113.7')
    expect(listUserSignIns).toHaveBeenCalledWith(11, 0, 10)
  })
})
