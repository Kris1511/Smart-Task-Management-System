import { AlertTriangle } from 'lucide-react'
import type { DashboardKpis } from '../../api/types'
import { cn } from '../../utils/cn'
import { formatPercent } from '../../utils/format'

interface Tile {
  label: string
  value: string
  unit?: string
  available: boolean
  alert?: boolean
}

export function KpiCards({ kpis }: { kpis: DashboardKpis }) {
  const tiles: Tile[] = [
    { label: 'Active projects', value: kpis.activeProjects.toLocaleString(), available: true },
    {
      label: 'Utilization rate',
      value: kpis.utilizationRate === null ? 'Unavailable' : formatPercent(kpis.utilizationRate),
      available: kpis.utilizationRate !== null,
    },
    {
      label: 'Average completion time',
      value: kpis.averageCompletionDays === null ? 'Unavailable' : kpis.averageCompletionDays.toFixed(1),
      unit: kpis.averageCompletionDays === null ? undefined : kpis.averageCompletionDays === 1 ? 'day' : 'days',
      available: kpis.averageCompletionDays !== null,
    },
    {
      label: 'At-risk projects',
      value: kpis.atRiskProjects.toLocaleString(),
      available: true,
      alert: kpis.atRiskProjects > 0,
    },
  ]

  return (
    <ul className="grid grid-cols-2 gap-3 md:grid-cols-4" aria-label="Key metrics">
      {tiles.map((tile) => (
        <li
          key={tile.label}
          className={cn(
            'flex min-h-28 flex-col justify-center rounded-xl border px-4 py-4 text-center',
            tile.alert ? 'border-critical/20 bg-critical/5' : 'border-transparent bg-brand-50',
          )}
        >
          <p className={cn('font-semibold text-ink', tile.available ? 'text-3xl' : 'text-base text-ink-muted')}>
            {tile.value}
            {tile.unit && <span className="ml-1 text-sm font-medium text-ink-muted">{tile.unit}</span>}
          </p>
          <p className="mt-1 flex items-center justify-center gap-1 text-xs text-ink-muted">
            {tile.alert && <AlertTriangle className="h-3.5 w-3.5 text-critical" aria-hidden="true" />}
            {tile.label}
          </p>
        </li>
      ))}
    </ul>
  )
}
