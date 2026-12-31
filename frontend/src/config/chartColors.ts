import type { TaskPriority, TaskStatus } from '../api/types'

/**
 * Chart colours: shades of grey, matching the black-and-white design.
 * - Task status: the workflow is an order, so it runs light → dark from To do to Done. Blocked is the one
 *   exception to that order and the one colour.
 * - Task priority: light → dark with increasing priority.
 * - Activity heatmap: light → dark with more activity.
 * Checked with the data-viz palette validator on white and on light grey (#ececec): even steps
 * and a visible light end (≥ 2:1). The lightest shades are below 3:1, so every chart using them must also
 * show names and values as text (legend with counts / percentages).
 * A shade follows the entity, never its rank — do not reorder or cycle these.
 */
export const STATUS_COLORS: Record<TaskStatus, string> = {
  TODO: '#a8a8a8',
  IN_PROGRESS: '#747474',
  IN_REVIEW: '#484848',
  DONE: '#1c1c1c',
  BLOCKED: '#c8403f',
}

export const PRIORITY_COLORS: Record<TaskPriority, string> = {
  LOW: '#a8a8a8',
  MEDIUM: '#747474',
  HIGH: '#484848',
  URGENT: '#1c1c1c',
}

/** Open tasks per person: grey bars; the overdue part has the colour that means "overdue" everywhere. */
export const WORKLOAD_COLORS = {
  onTime: '#747474',
  overdue: '#c8403f',
} as const

/** Sequential ramp for heatmap intensity; index 0 is "no activity". */
export const HEATMAP_RAMP = ['#efefef', '#d6d6d6', '#b8b8b8', '#969696', '#717171', '#4a4a4a', '#1c1c1c']

/**
 * Trend lines (Analytics: tasks created vs completed): grey and black. Far apart for every kind of colour
 * vision (ΔE 40.6), both ≥ 3:1 contrast on white, and each line carries its name at its end.
 */
export const TREND_COLORS = {
  created: '#8a8a8a',
  completed: '#1c1c1c',
} as const

/** Estimated next to recorded time: the same two shades, each bar with its value in words. */
export const EFFORT_COLORS = {
  estimated: '#8a8a8a',
  recorded: '#1c1c1c',
} as const
