import type { HTMLAttributes, ReactNode } from 'react'
import { cn } from '../../utils/cn'

const TONES = {
  white: 'bg-surface shadow-card',
  dark: 'tone-dark shadow-card',
}

export function Card({ tone = 'white', className, ...rest }: HTMLAttributes<HTMLElement> & { tone?: keyof typeof TONES }) {
  return <section className={cn('animate-rise rounded-card p-5', TONES[tone], className)} {...rest} />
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
        <h2 id={titleId} className="text-lg font-semibold tracking-tight text-ink">
          {title}
        </h2>
        {subtitle && <p className="mt-0.5 text-sm text-ink-muted">{subtitle}</p>}
      </div>
      {actions && <div className="flex shrink-0 items-center gap-1">{actions}</div>}
    </div>
  )
}
