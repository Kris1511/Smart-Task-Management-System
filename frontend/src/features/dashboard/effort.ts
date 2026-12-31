import type { Effort } from '../../api/types'
import { formatPercent } from '../../utils/format'

/** Recorded ÷ estimated time (1.1 = 10 % more than estimated); null if no task can be compared. */
export function effortRatio(effort: Pick<Effort, 'estimatedMinutes' | 'trackedSeconds'>): number | null {
  return effort.estimatedMinutes === 0 ? null : effort.trackedSeconds / 60 / effort.estimatedMinutes
}

/** "10% more than estimated". */
export function describeEffort(ratio: number): string {
  const difference = Math.round((ratio - 1) * 100) / 100
  if (difference === 0) return 'as estimated'
  return `${formatPercent(Math.abs(difference))} ${difference > 0 ? 'more' : 'less'} than estimated`
}
