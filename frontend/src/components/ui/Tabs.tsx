import { NavLink } from 'react-router'
import { cn } from '../../utils/cn'

export interface Tab {
  to: string
  label: string
  /** Active only on exactly this address. */
  end?: boolean
}

/** Switches between the screens of one area. */
export function Tabs({ label, tabs }: { label: string; tabs: Tab[] }) {
  return (
    <nav aria-label={label} className="flex max-w-full gap-1 overflow-x-auto rounded-full bg-surface p-1 shadow-card">
      {tabs.map((tab) => (
        <NavLink
          key={tab.to}
          to={tab.to}
          end={tab.end}
          className={({ isActive }) =>
            cn(
              'rounded-full px-3 py-1.5 text-sm font-medium whitespace-nowrap transition-colors duration-200 sm:px-4',
              isActive ? 'bg-brand-500 text-on-brand' : 'text-ink-muted hover:bg-canvas hover:text-ink',
            )
          }
        >
          {tab.label}
        </NavLink>
      ))}
    </nav>
  )
}
