import { AlertCircle, CheckCircle2, X } from 'lucide-react'
import { useEffect } from 'react'
import { createPortal } from 'react-dom'
import { cn } from '../../utils/cn'
import { IconButton } from './Button'

export interface ToastMessage {
  tone: 'success' | 'error'
  text: string
}

const SHOWN_MS = 5_000

/**
 * Short message at the bottom of the window, for actions whose place on the page may be scrolled out of view. A success
 * disappears by itself; an error stays until it is dismissed. `onDismiss` must keep its identity between renders.
 */
export function Toast({ message, onDismiss }: { message: ToastMessage | null; onDismiss: () => void }) {
  useEffect(() => {
    if (message?.tone !== 'success') return
    const timer = setTimeout(onDismiss, SHOWN_MS)
    return () => clearTimeout(timer)
  }, [message, onDismiss])

  if (!message) return null
  const error = message.tone === 'error'
  // On the page itself: an animated panel would otherwise carry it along.
  return createPortal(
    <div className="pointer-events-none fixed inset-x-0 bottom-5 z-50 flex justify-center px-4">
      <div
        role={error ? 'alert' : 'status'}
        className={cn(
          'pointer-events-auto flex max-w-xl animate-pop items-center gap-3 rounded-xl border bg-surface py-2 pr-2 pl-4 text-sm text-ink shadow-2xl',
          error ? 'border-critical/40' : 'border-good/30',
        )}
      >
        {error ? (
          <AlertCircle className="h-4 w-4 shrink-0 text-critical" aria-hidden="true" />
        ) : (
          <CheckCircle2 className="h-4 w-4 shrink-0 text-good" aria-hidden="true" />
        )}
        <span className="min-w-0 break-words">{message.text}</span>
        <IconButton label="Dismiss message" className="h-7 w-7 shrink-0" onClick={onDismiss}>
          <X className="h-4 w-4" />
        </IconButton>
      </div>
    </div>,
    document.body,
  )
}
