import type { HTMLAttributes, ReactNode } from 'react'
import { cn } from '../../utils/cn'

export function Card({ className, ...rest }: HTMLAttributes<HTMLElement>) {
  return <section className={cn('rounded-card border border-line bg-surface p-5', className)} {...rest} />
}

export function CardHeader({
  title,
  subtitle,
  actions,
  titleId,
}: {
  title: ReactNode
  subtitle?: ReactNode
  actions?: ReactNode
  /** Pass and reference via aria-labelledby on the Card for accessible regions. */
  titleId?: string
}) {
  return (
    <div className="mb-4 flex items-start justify-between gap-3">
      <div>
        <h2 id={titleId} className="text-base font-semibold text-ink">
          {title}
        </h2>
        {subtitle && <p className="mt-0.5 text-sm text-ink-muted">{subtitle}</p>}
      </div>
      {actions && <div className="flex shrink-0 items-center gap-1">{actions}</div>}
    </div>
  )
}
