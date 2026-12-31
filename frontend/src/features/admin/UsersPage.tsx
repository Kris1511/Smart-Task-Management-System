import { CheckCircle2, CircleSlash, History, KeyRound, Pencil, ShieldCheck, ShieldOff, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { ROLES, type Role, type User, type UserQuery } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Badge } from '../../components/ui/Badge'
import { Button, IconButton } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { FilterSelect, Pagination, SearchInput, SuccessNotice } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useDebouncedValue } from '../../hooks/useDebouncedValue'
import { formatDate, ROLE_LABELS } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { useUsers } from './queries'
import { CreateUserDialog, DisableTwoFactorDialog, EditUserDialog, ResetPasswordDialog, SignInHistoryDialog } from './UserDialogs'

const PAGE_SIZE = 20

const SORT_OPTIONS: Array<{ value: NonNullable<UserQuery['sort']>; label: string }> = [
  { value: 'fullName,asc', label: 'Name (A–Z)' },
  { value: 'fullName,desc', label: 'Name (Z–A)' },
  { value: 'createdAt,desc', label: 'Newest first' },
  { value: 'createdAt,asc', label: 'Oldest first' },
  { value: 'role,asc', label: 'Role' },
]

type StatusFilter = 'all' | 'active' | 'inactive'

/** FR-02: administrators manage accounts. The route is ADMIN-only and so is every /api/users call. */
export function UsersPage() {
  const { state } = useAuth()
  const currentUserId = state.user?.id

  const [search, setSearch] = useState('')
  const [role, setRole] = useState<Role | ''>('')
  const [status, setStatus] = useState<StatusFilter>('all')
  const [sort, setSort] = useState<NonNullable<UserQuery['sort']>>('fullName,asc')
  const [page, setPage] = useState(0)
  const q = useDebouncedValue(search.trim(), 300)

  const query: UserQuery = {
    q: q || undefined,
    role: role || undefined,
    active: status === 'all' ? undefined : status === 'active',
    page,
    size: PAGE_SIZE,
    sort,
  }
  const users = useUsers(query)

  const [creating, setCreating] = useState(false)
  const [editing, setEditing] = useState<User | null>(null)
  const [resetting, setResetting] = useState<User | null>(null)
  const [unprotecting, setUnprotecting] = useState<User | null>(null)
  const [reviewing, setReviewing] = useState<User | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  /** Any filter change goes back to the first page. */
  const filter = <T,>(setter: (value: T) => void) => (value: T) => {
    setter(value)
    setPage(0)
  }
  const filtersActive = Boolean(q || role || status !== 'all')
  const clearFilters = () => {
    setSearch('')
    setRole('')
    setStatus('all')
    setPage(0)
  }

  const columns: Column<User>[] = [
    {
      key: 'user',
      header: 'User',
      render: (user) => (
        <div className="flex items-center gap-3">
          <Avatar name={user.fullName} size="sm" />
          <div className="min-w-0">
            <p className="truncate font-medium text-ink">
              {user.fullName}
              {user.id === currentUserId && <span className="ml-1.5 text-xs font-normal text-ink-muted">(you)</span>}
            </p>
            <p className="truncate text-xs text-ink-muted">{user.email}</p>
          </div>
        </div>
      ),
    },
    { key: 'role', header: 'Role', render: (user) => <Badge>{ROLE_LABELS[user.role]}</Badge> },
    {
      key: 'jobTitle',
      header: 'Job title',
      className: 'hidden md:table-cell',
      render: (user) => user.jobTitle ?? <span className="text-ink-subtle">—</span>,
    },
    {
      key: 'status',
      header: 'Status',
      render: (user) => (
        <div className="flex flex-wrap gap-1">
          <AccountStatusBadge active={user.active} />
          {user.twoFactorEnabled && (
            <Badge>
              <ShieldCheck className="h-3.5 w-3.5 text-ink-muted" aria-hidden="true" />
              Two-factor
            </Badge>
          )}
        </div>
      ),
    },
    {
      key: 'created',
      header: 'Added',
      className: 'hidden lg:table-cell whitespace-nowrap',
      render: (user) => formatDate(user.createdAt),
    },
    {
      key: 'actions',
      header: <span className="sr-only">Actions</span>,
      align: 'right',
      render: (user) => (
        <div className="flex justify-end gap-1">
          <IconButton label={`Edit ${user.fullName}`} onClick={() => setEditing(user)}>
            <Pencil className="h-4 w-4" />
          </IconButton>
          <IconButton label={`Reset password for ${user.fullName}`} onClick={() => setResetting(user)}>
            <KeyRound className="h-4 w-4" />
          </IconButton>
          <IconButton label={`Sign-in history of ${user.fullName}`} onClick={() => setReviewing(user)}>
            <History className="h-4 w-4" />
          </IconButton>
          {user.twoFactorEnabled && (
            <IconButton label={`Turn off two-factor sign-in for ${user.fullName}`} onClick={() => setUnprotecting(user)}>
              <ShieldOff className="h-4 w-4" />
            </IconButton>
          )}
        </div>
      ),
    },
  ]

  return (
    <>
      <PageHeader
        title="User management"
        description="Create accounts, assign roles and activate or deactivate access."
        actions={
          <Button icon={<UserPlus className="h-4 w-4" />} onClick={() => setCreating(true)}>
            Add user
          </Button>
        }
      />

      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />

      <Card aria-label="Users">
        <div className="mb-4 flex flex-wrap items-end gap-3">
          <SearchInput label="Search users" value={search} onChange={filter(setSearch)} placeholder="Search name, email or job title" />
          <FilterSelect label="Role" value={role} onChange={(v) => filter(setRole)(v as Role | '')}>
            <option value="">All roles</option>
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {ROLE_LABELS[r]}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect label="Status" value={status} onChange={(v) => filter(setStatus)(v as StatusFilter)}>
            <option value="all">All statuses</option>
            <option value="active">Active</option>
            <option value="inactive">Inactive</option>
          </FilterSelect>
          <FilterSelect label="Sort" value={sort} onChange={(v) => setSort(v as typeof sort)}>
            {SORT_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </FilterSelect>
        </div>

        {users.isPending ? (
          <LoadingState label="Loading users…" />
        ) : users.isError ? (
          <ErrorState title="Could not load users" message={users.error.message} onRetry={() => void users.refetch()} />
        ) : (
          <div aria-busy={users.isFetching || undefined} className={users.isPlaceholderData ? 'opacity-60 transition-opacity' : undefined}>
            <DataTable
              caption="User accounts"
              columns={columns}
              rows={users.data.content}
              rowKey={(user) => user.id}
              empty={
                <EmptyState
                  title={filtersActive ? 'No users match these filters' : 'No users yet'}
                  description={filtersActive ? 'Try a different search or clear the filters.' : 'Add the first team member to get started.'}
                  action={
                    filtersActive ? (
                      <Button variant="secondary" size="sm" onClick={clearFilters}>
                        Clear filters
                      </Button>
                    ) : undefined
                  }
                />
              }
            />
            <Pagination
              page={users.data.page}
              size={users.data.size}
              total={users.data.totalElements}
              totalPages={users.data.totalPages}
              onPage={setPage}
            />
          </div>
        )}
      </Card>

      <CreateUserDialog
        open={creating}
        onClose={() => setCreating(false)}
        onCreated={(user) => setNotice(`${user.fullName} was added as ${ROLE_LABELS[user.role]}.`)}
      />
      {editing && (
        <EditUserDialog
          key={editing.id}
          user={editing}
          isSelf={editing.id === currentUserId}
          onClose={() => setEditing(null)}
          onSaved={(user) => {
            setEditing(null)
            setNotice(`Changes to ${user.fullName} were saved.`)
          }}
        />
      )}
      {resetting && (
        <ResetPasswordDialog
          key={resetting.id}
          user={resetting}
          onClose={() => setResetting(null)}
          onDone={(user) => {
            setResetting(null)
            setNotice(`The password for ${user.fullName} was reset.`)
          }}
        />
      )}
      {unprotecting && (
        <DisableTwoFactorDialog
          user={unprotecting}
          onClose={() => setUnprotecting(null)}
          onDone={(user) => {
            setUnprotecting(null)
            setNotice(`Two-factor sign-in was turned off for ${user.fullName}.`)
          }}
        />
      )}
      {reviewing && <SignInHistoryDialog user={reviewing} onClose={() => setReviewing(null)} />}
    </>
  )
}

function AccountStatusBadge({ active }: { active: boolean }) {
  return active ? (
    <Badge className="border-good/30 bg-good/5">
      <CheckCircle2 className="h-3.5 w-3.5 text-good" aria-hidden="true" />
      Active
    </Badge>
  ) : (
    <Badge>
      <CircleSlash className="h-3.5 w-3.5 text-ink-muted" aria-hidden="true" />
      Inactive
    </Badge>
  )
}
