import { CheckCircle2, Search, X } from 'lucide-react'
import type { ReactNode } from 'react'
import { Button, IconButton } from './Button'

/** Search box for list screens. The label is visually hidden but announced. */
export function SearchInput({ label, value, onChange, placeholder }: { label: string; value: string; onChange: (value: string) => void; placeholder?: string }) {
  return (
    <label className="relative min-w-56 flex-1">
      <span className="sr-only">{label}</span>
      <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-ink-subtle" aria-hidden="true" />
      <input
        type="search"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
        className="h-10 w-full rounded-full border border-line bg-surface pr-4 pl-9 text-sm transition placeholder:text-ink-subtle focus:border-brand-500 focus:ring-3 focus:ring-brand-500/15 focus:outline-none"
      />
    </label>
  )
}

/** Compact labelled select for filter rows. */
export function FilterSelect({ label, value, onChange, children }: { label: string; value: string; onChange: (value: string) => void; children: ReactNode }) {
  return (
    <label className="flex flex-col gap-1 text-xs font-medium text-ink-muted">
      {label}
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="h-10 rounded-full border border-line bg-surface px-3.5 text-sm font-normal text-ink transition focus:border-brand-500 focus:ring-3 focus:ring-brand-500/15 focus:outline-none"
      >
        {children}
      </select>
    </label>
  )
}

/** "Showing 21–40 of 95" with Previous / Next. Renders nothing for an empty list. */
export function Pagination({ page, size, total, totalPages, onPage }: { page: number; size: number; total: number; totalPages: number; onPage: (page: number) => void }) {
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

/** Dismissible confirmation after a successful action (announced politely to screen readers). */
export function SuccessNotice({ message, onDismiss }: { message: string | null; onDismiss: () => void }) {
  if (!message) return null
  return (
    <div role="status" className="mb-4 flex animate-pop items-center justify-between gap-3 rounded-full border border-good/30 bg-surface py-1.5 pr-2 pl-4 shadow-card text-sm text-ink">
      <span className="flex items-center gap-2">
        <CheckCircle2 className="h-4 w-4 shrink-0 text-good" aria-hidden="true" />
        {message}
      </span>
      <IconButton label="Dismiss message" className="h-7 w-7" onClick={onDismiss}>
        <X className="h-4 w-4" />
      </IconButton>
    </div>
  )
}
