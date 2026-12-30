import { Bell, X } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import { Link, useLocation } from 'react-router'
import type { AppNotification } from '../../api/types'
import { IconButton } from '../../components/ui/Button'
import { notificationTarget } from './notificationTarget'
import { useMarkNotificationRead } from './queries'
import { useLiveUpdates } from './useLiveUpdates'

const SHOWN_MS = 7_000

/** Keeps the open page up to date and shows new notifications for a moment, the latest with its text. */
export function LiveUpdates() {
  const { pathname } = useLocation()
  const [arrived, setArrived] = useState<AppNotification[]>([])
  const markRead = useMarkNotificationRead()

  useLiveUpdates(useCallback((notification) => setArrived((list) => [...list, notification]), []))

  const dismiss = () => setArrived([])
  useEffect(() => {
    if (arrived.length === 0) return
    const timer = setTimeout(() => setArrived([]), SHOWN_MS)
    return () => clearTimeout(timer)
  }, [arrived])

  const latest = arrived.at(-1)
  const target = latest ? notificationTarget(latest) : null
  const link = 'font-medium text-brand-600 hover:underline'

  // The region is always there: screen readers only announce what appears inside a region they already know.
  return createPortal(
    <div aria-live="polite" className="pointer-events-none fixed inset-x-0 top-4 z-50 flex justify-end px-4 sm:top-20 sm:px-6">
      {/* The page with all notifications shows new ones by itself. */}
      {latest && pathname !== '/notifications' && (
        <div className="pointer-events-auto flex w-full max-w-sm animate-pop items-start gap-3 rounded-xl border border-line bg-surface py-3 pr-2 pl-4 text-sm text-ink shadow-2xl">
          <Bell className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <div className="min-w-0 flex-1">
            <p className="font-semibold">{latest.title}</p>
            <p className="line-clamp-3 break-words text-ink-muted">{latest.message}</p>
            <p className="mt-1 flex flex-wrap gap-x-4">
              {target && (
                <Link
                  to={target.to}
                  className={link}
                  onClick={() => {
                    markRead.mutate(latest.id)
                    dismiss()
                  }}
                >
                  {target.label}
                </Link>
              )}
              {arrived.length > 1 && (
                <Link to="/notifications" className={link} onClick={dismiss}>
                  {arrived.length - 1} more
                </Link>
              )}
            </p>
          </div>
          <IconButton label="Dismiss notification" className="h-7 w-7 shrink-0" onClick={dismiss}>
            <X className="h-4 w-4" />
          </IconButton>
        </div>
      )}
    </div>,
    document.body,
  )
}
