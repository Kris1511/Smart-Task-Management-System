import type { PeriodTotals as Totals } from '../../api/types'
import { StatTiles } from '../../components/ui/StatTiles'

/** Created and completed in the period; open and overdue right now. */
export function PeriodTotals({ totals, label }: { totals: Totals; label: string }) {
  return (
    <StatTiles
      label={label}
      tiles={[
        { label: 'Tasks created', value: totals.created.toLocaleString(), hint: 'In this period' },
        { label: 'Tasks completed', value: totals.completed.toLocaleString(), hint: 'In this period' },
        { label: 'Open tasks', value: totals.open.toLocaleString(), hint: 'Right now' },
        { label: 'Overdue tasks', value: totals.overdue.toLocaleString(), alert: totals.overdue > 0, hint: 'Right now' },
      ]}
    />
  )
}
