import { AlertTriangle } from 'lucide-react'
import { cn } from '../../utils/cn'

export interface StatTile {
  label: string
  value: string
  unit?: string
  /** False shows the value as muted text, e.g. "Unavailable". */
  available?: boolean
  /** Highlights a number that needs attention, with an icon so it does not rely on colour. */
  alert?: boolean
  /** One short line saying what the number counts. */
  hint: string
}

/** Row of headline numbers. Values use proportional figures (they stand alone, not in a column). */
export function StatTiles({ tiles, label }: { tiles: StatTile[]; label: string }) {
  return (
    <ul className="stagger grid grid-cols-2 gap-3 md:grid-cols-4" aria-label={label}>
      {tiles.map((tile) => {
        const available = tile.available ?? true
        return (
          <li
            key={tile.label}
            className={cn(
              'tone-light flex min-h-32 animate-rise flex-col justify-center rounded-xl px-4 py-4 text-center transition-transform duration-300 ease-out-soft hover:-translate-y-1',
              tile.alert ? 'bg-white ring-2 ring-critical/60 ring-inset' : 'bg-gradient-to-br from-[#e9e9ea] to-[#cfcfd1]',
            )}
          >
            <p className={cn('font-semibold text-ink', available ? 'text-4xl tracking-tight' : 'text-base text-ink-muted')}>
              {tile.value}
              {tile.unit && <span className="ml-1 text-sm font-medium text-ink-muted">{tile.unit}</span>}
            </p>
            <p className="mt-1 flex items-center justify-center gap-1 text-xs font-medium text-ink">
              {tile.alert && <AlertTriangle className="h-3.5 w-3.5 text-critical" aria-hidden="true" />}
              {tile.label}
            </p>
            <p className="mt-0.5 text-[11px] leading-tight text-ink-muted">{tile.hint}</p>
          </li>
        )
      })}
    </ul>
  )
}
