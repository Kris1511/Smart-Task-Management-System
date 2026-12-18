import { CheckCircle2, CircleSlash, KeyRound, Pencil, Search, UserPlus, X } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { ROLES, type Role, type User, type UserQuery } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Badge } from '../../components/ui/Badge'
import { Button, IconButton } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/States'
import { useDebouncedValue } from '../../hooks/useDebouncedValue'
import { formatDate, ROLE_LABELS } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { useUsers } from './queries'
import { CreateUserDialog, EditUserDialog, ResetPasswordDialog } from './UserDialogs'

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
    { key: 'status', header: 'Status', render: (user) => <AccountStatusBadge active={user.active} /> },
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

      {notice && (
        <div role="status" className="mb-4 flex items-center justify-between gap-3 rounded-lg border border-good/30 bg-good/5 px-3 py-2 text-sm text-ink">
          <span className="flex items-center gap-2">
            <CheckCircle2 className="h-4 w-4 text-good" aria-hidden="true" />
            {notice}
          </span>
          <IconButton label="Dismiss message" className="h-7 w-7" onClick={() => setNotice(null)}>
            <X className="h-4 w-4" />
          </IconButton>
        </div>
      )}

      <Card aria-label="Users">
        <div className="mb-4 flex flex-wrap items-end gap-3">
          <label className="relative min-w-56 flex-1">
            <span className="sr-only">Search users</span>
            <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-ink-subtle" aria-hidden="true" />
            <input
              type="search"
              value={search}
              onChange={(e) => filter(setSearch)(e.target.value)}
              placeholder="Search name, email or job title"
              className="h-10 w-full rounded-lg border border-line bg-surface pr-3 pl-9 text-sm placeholder:text-ink-subtle focus:ring-2 focus:ring-brand-500/30 focus:outline-none"
            />
          </label>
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

function FilterSelect({ label, value, onChange, children }: { label: string; value: string; onChange: (value: string) => void; children: ReactNode }) {
  return (
    <label className="flex flex-col gap-1 text-xs font-medium text-ink-muted">
      {label}
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="h-10 rounded-lg border border-line bg-surface px-3 text-sm font-normal text-ink focus:ring-2 focus:ring-brand-500/30 focus:outline-none"
      >
        {children}
      </select>
    </label>
  )
}

function Pagination({ page, size, total, totalPages, onPage }: { page: number; size: number; total: number; totalPages: number; onPage: (page: number) => void }) {
  if (total === 0) return null
  const first = page * size + 1
  const last = Math.min(total, (page + 1) * size)
  return (
    <nav aria-label="Pagination" className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-line pt-4 text-sm text-ink-muted">
      <p>
        Showing <span className="font-medium text-ink tabular-nums">{first}–{last}</span> of{' '}
        <span className="font-medium text-ink tabular-nums">{total}</span>
      </p>
      <div className="flex gap-2">
        <Button variant="secondary" size="sm" disabled={page === 0} onClick={() => onPage(page - 1)}>
          Previous
        </Button>
        <Button variant="secondary" size="sm" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>
          Next
        </Button>
      </div>
    </nav>
  )
}
