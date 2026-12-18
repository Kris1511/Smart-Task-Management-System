import { Bell, ChevronDown, LogOut, Menu, Search, Settings, UserRound } from 'lucide-react'
import { useCallback, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router'
import { Avatar } from '../components/ui/Avatar'
import { IconButton } from '../components/ui/Button'
import { useAuth } from '../features/auth/AuthContext'
import { useUnreadNotificationCount } from '../features/notifications/queries'
import { useDismiss } from '../hooks/useDismiss'
import { firstName, ROLE_LABELS } from '../utils/format'

export function TopBar({ onOpenMenu }: { onOpenMenu: () => void }) {
  const { state } = useAuth()
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const user = state.user

  const submitSearch = (event: FormEvent) => {
    event.preventDefault()
    const q = query.trim()
    if (q) navigate(`/tasks?q=${encodeURIComponent(q)}`)
  }

  return (
    <header className="flex items-center gap-3 rounded-card border border-line bg-surface px-4 py-3 sm:px-5">
      <IconButton label="Open navigation menu" onClick={onOpenMenu} className="lg:hidden">
        <Menu className="h-5 w-5" />
      </IconButton>

      <div className="min-w-0 flex-1">
        {user && (
          <>
            <p className="truncate text-base font-semibold text-ink">Welcome back, {firstName(user.fullName)}!</p>
            <p className="hidden truncate text-xs text-ink-muted sm:block">Here's what's happening with your team today</p>
          </>
        )}
      </div>

      <form role="search" onSubmit={submitSearch} className="hidden md:block">
        <label htmlFor="global-search" className="sr-only">
          Search tasks
        </label>
        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-ink-subtle" aria-hidden="true" />
          <input
            id="global-search"
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search tasks…"
            className="h-10 w-56 rounded-lg border border-line bg-surface pr-3 pl-9 text-sm placeholder:text-ink-subtle focus:ring-2 focus:ring-brand-500/30 focus:outline-none lg:w-72"
          />
        </div>
      </form>

      <NotificationBell />

      {user && <UserMenu fullName={user.fullName} email={user.email} roleLabel={ROLE_LABELS[user.role]} />}
    </header>
  )
}

function UserMenu({ fullName, email, roleLabel }: { fullName: string; email: string; roleLabel: string }) {
  const { logout } = useAuth()
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const close = useCallback(() => setOpen(false), [])
  useDismiss(ref, open, close)

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
        className="flex items-center gap-2 rounded-lg p-1 text-left transition-colors hover:bg-page"
      >
        <Avatar name={fullName} />
        <span className="hidden min-w-0 lg:block">
          <span className="block max-w-40 truncate text-sm font-medium text-ink">{fullName}</span>
          <span className="block max-w-40 truncate text-xs text-ink-muted">{email}</span>
        </span>
        <ChevronDown className="hidden h-4 w-4 text-ink-muted sm:block" aria-hidden="true" />
        <span className="sr-only">Open user menu</span>
      </button>

      {open && (
        <div
          role="menu"
          className="absolute right-0 z-30 mt-2 w-56 rounded-xl border border-line bg-surface p-1.5 shadow-lg"
        >
          <div className="border-b border-line px-3 py-2">
            <p className="truncate text-sm font-medium">{fullName}</p>
            <p className="truncate text-xs text-ink-muted">{roleLabel}</p>
          </div>
          <MenuLink to="/profile" icon={<UserRound className="h-4 w-4" />} label="My profile" onSelect={close} />
          <MenuLink to="/settings" icon={<Settings className="h-4 w-4" />} label="Settings" onSelect={close} />
          <button
            type="button"
            role="menuitem"
            onClick={() => void logout()}
            className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-sm text-ink-muted hover:bg-page hover:text-ink"
          >
            <LogOut className="h-4 w-4" aria-hidden="true" />
            Logout
          </button>
        </div>
      )}
    </div>
  )
}

function MenuLink({ to, icon, label, onSelect }: { to: string; icon: ReactNode; label: string; onSelect: () => void }) {
  return (
    <Link
      to={to}
      role="menuitem"
      onClick={onSelect}
      className="flex items-center gap-2 rounded-lg px-3 py-2 text-sm text-ink-muted hover:bg-page hover:text-ink"
    >
      <span aria-hidden="true">{icon}</span>
      {label}
    </Link>
  )
}

/** Bell with the unread count, refreshed every minute while the tab is visible. */
function NotificationBell() {
  const { data: unread = 0 } = useUnreadNotificationCount()
  const label = unread > 0 ? `Notifications, ${unread} unread` : 'Notifications'
  return (
    <Link
      to="/notifications"
      aria-label={label}
      title={label}
      className="relative inline-flex h-10 w-10 items-center justify-center rounded-full border border-line text-ink-muted transition-colors hover:bg-page hover:text-ink"
    >
      <Bell className="h-[18px] w-[18px]" aria-hidden="true" />
      {unread > 0 && (
        <span
          aria-hidden="true"
          className="absolute -top-1 -right-1 min-w-5 rounded-full bg-critical px-1.5 text-center text-[11px] leading-5 font-semibold text-white tabular-nums"
        >
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  )
}
