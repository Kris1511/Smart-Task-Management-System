import { cn } from '../../utils/cn'
import { initials } from '../../utils/format'

/** Initials avatar. Profile photos are not part of the MVP. */
export function Avatar({ name, size = 'md', className }: { name: string; size?: 'sm' | 'md'; className?: string }) {
  return (
    <span
      aria-hidden="true"
      className={cn(
        'inline-flex shrink-0 items-center justify-center rounded-full bg-brand-100 font-semibold text-brand-700',
        size === 'sm' ? 'h-8 w-8 text-xs' : 'h-9 w-9 text-sm',
        className,
      )}
    >
      {initials(name)}
    </span>
  )
}
