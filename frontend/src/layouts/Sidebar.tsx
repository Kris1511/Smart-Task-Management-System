import { LogOut } from 'lucide-react'
import { NavLink } from 'react-router'
import { useAuth } from '../features/auth/AuthContext'
import { GENERAL_NAV, MAIN_NAV, visibleFor, type NavItem } from '../routes/navigation'
import { cn } from '../utils/cn'
import { BrandMark } from './BrandMark'

export function Sidebar({ onNavigate }: { onNavigate?: () => void }) {
  const { state, logout } = useAuth()
  const role = state.user?.role

  return (
    <div className="flex h-full flex-col">
      <div className="px-5 pt-6 pb-8">
        <BrandMark />
      </div>

      <nav aria-label="Main" className="flex flex-1 flex-col gap-8 overflow-y-auto px-3 pb-6">
        <NavSection title="Menu" items={visibleFor(MAIN_NAV, role)} onNavigate={onNavigate} />

        <div>
          <NavSection title="General" items={visibleFor(GENERAL_NAV, role)} onNavigate={onNavigate} />
          <button
            type="button"
            onClick={() => void logout()}
            className="mt-1 flex w-full items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium text-ink-muted transition-colors hover:bg-page hover:text-ink"
          >
            <LogOut className="h-[18px] w-[18px]" aria-hidden="true" />
            Logout
          </button>
        </div>
      </nav>
    </div>
  )
}

function NavSection({ title, items, onNavigate }: { title: string; items: NavItem[]; onNavigate?: () => void }) {
  return (
    <div>
      <p className="mb-2 px-3 text-xs font-medium tracking-wide text-ink-subtle">{title}</p>
      <ul className="flex flex-col gap-1">
        {items.map((item) => (
          <li key={item.to}>
            <NavLink
              to={item.to}
              onClick={onNavigate}
              className={({ isActive }) =>
                cn(
                  'flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors',
                  isActive ? 'bg-brand-50 text-brand-600' : 'text-ink-muted hover:bg-page hover:text-ink',
                )
              }
            >
              <item.icon className="h-[18px] w-[18px]" aria-hidden="true" />
              {item.label}
            </NavLink>
          </li>
        ))}
      </ul>
    </div>
  )
}
