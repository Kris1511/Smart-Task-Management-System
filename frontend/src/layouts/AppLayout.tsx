import { FlaskConical, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Outlet, useLocation } from 'react-router'
import { IconButton } from '../components/ui/Button'
import { DEMO_MODE } from '../config/app'
import { LiveUpdates } from '../features/notifications/LiveUpdates'
import { Sidebar } from './Sidebar'
import { TopBar } from './TopBar'

/** Authenticated application shell: sidebar + top bar + routed content. */
export function AppLayout() {
  const { pathname } = useLocation()
  // The drawer is open only on the route it was opened from, so any navigation closes it.
  const [openedOn, setOpenedOn] = useState<string | null>(null)
  const mobileNavOpen = openedOn === pathname
  const setMobileNavOpen = (open: boolean) => setOpenedOn(open ? pathname : null)

  useEffect(() => {
    if (!mobileNavOpen) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpenedOn(null)
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [mobileNavOpen])

  return (
    <div className="min-h-full">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-4 focus:py-2"
      >
        Skip to content
      </a>

      {DEMO_MODE && (
        <div role="note" className="flex items-center justify-center gap-2 bg-warning/20 px-4 py-1.5 text-xs font-medium text-ink">
          <FlaskConical className="h-3.5 w-3.5" aria-hidden="true" />
          Demo mode — showing sample data, no backend connected.
        </div>
      )}

      <LiveUpdates />

      <div className="mx-auto flex max-w-[1680px] gap-5 p-3 sm:p-5">
        {/* Desktop sidebar */}
        <aside className="sticky top-5 hidden h-[calc(100vh-2.5rem)] w-60 shrink-0 rounded-card bg-surface shadow-card lg:block">
          <Sidebar />
        </aside>

        {/* Mobile drawer */}
        {mobileNavOpen && (
          <div className="fixed inset-0 z-40 lg:hidden" role="dialog" aria-modal="true" aria-label="Navigation menu">
            <div className="absolute inset-0 animate-fade bg-black/45" onClick={() => setMobileNavOpen(false)} aria-hidden="true" />
            <aside className="absolute inset-y-0 left-0 w-72 max-w-[85vw] animate-slide-in rounded-r-card bg-surface shadow-2xl">
              <IconButton
                label="Close navigation menu"
                onClick={() => setMobileNavOpen(false)}
                className="absolute top-5 right-3"
              >
                <X className="h-5 w-5" />
              </IconButton>
              <Sidebar onNavigate={() => setMobileNavOpen(false)} />
            </aside>
          </div>
        )}

        <div className="flex min-w-0 flex-1 flex-col gap-4">
          <TopBar onOpenMenu={() => setMobileNavOpen(true)} />
          <main id="main-content" tabIndex={-1} className="stagger min-w-0 flex-1 focus:outline-none">
            <Outlet />
          </main>
        </div>
      </div>
    </div>
  )
}
