import type { Performance } from '../../api/types'
import { StatTiles, type StatTile } from '../../components/ui/StatTiles'
import { formatDuration, formatMinutes } from '../../utils/duration'
import { formatPercent } from '../../utils/format'
import { effortRatio } from '../dashboard/effort'

/** A figure that cannot be calculated says so instead of showing 0. */
export function PerformanceTiles({ performance, completed }: { performance: Performance; completed: number }) {
  const { completedBefore, averageCompletionDays: days, onTime, late, onTimeRate, effort } = performance
  const difference = completed - completedBefore
  const ratio = effortRatio(effort)
  const tiles: StatTile[] = [
    {
      label: 'Completed, against the period before',
      value: difference === 0 ? '±0' : `${difference > 0 ? '+' : '−'}${Math.abs(difference).toLocaleString()}`,
      hint: `${completed.toLocaleString()} now, ${completedBefore.toLocaleString()} before`,
    },
    {
      label: 'Average completion time',
      value: days === null ? 'Unavailable' : days.toFixed(1),
      unit: days === null ? undefined : days === 1 ? 'day' : 'days',
      available: days !== null,
      hint: days === null ? 'Nothing was completed' : 'From creation to completion',
    },
    {
      label: 'Completed on time',
      value: onTimeRate === null ? 'Unavailable' : formatPercent(onTimeRate),
      available: onTimeRate !== null,
      hint: onTimeRate === null ? 'No completed task had a due date' : `${onTime} of ${onTime + late} tasks with a due date`,
    },
    {
      label: 'Recorded of the estimated time',
      value: ratio === null ? 'Unavailable' : formatPercent(ratio),
      available: ratio !== null,
      hint:
        ratio === null
          ? 'No completed task has an estimate and recorded time'
          : `${formatDuration(effort.trackedSeconds)} of ${formatMinutes(effort.estimatedMinutes)}, ${effort.tasks} ${effort.tasks === 1 ? 'task' : 'tasks'}`,
    },
  ]
  return <StatTiles tiles={tiles} label="Performance" />
}
