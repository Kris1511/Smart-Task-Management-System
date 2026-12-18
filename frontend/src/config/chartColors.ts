import type { TaskPriority, TaskStatus } from '../api/types'

/**
 * Chart colours. Validated with the data-viz palette validator (light surface #ffffff):
 * - Task status: categorical slots 1–5 in this fixed order (worst adjacent CVD ΔE 11.8).
 *   Four slots sit below 3:1 contrast, so every chart using them must also show
 *   names and values as text (legend with counts / percentages).
 * - Task priority: ordinal blue ramp, light → dark with increasing priority.
 * - Activity heatmap: sequential blue ramp.
 * Colour follows the entity, never its rank — do not reorder or cycle these.
 */
export const STATUS_COLORS: Record<TaskStatus, string> = {
  TODO: '#257de0',
  IN_PROGRESS: '#f47230',
  IN_REVIEW: '#00b894',
  DONE: '#f2a600',
  BLOCKED: '#ee7fac',
}

export const PRIORITY_COLORS: Record<TaskPriority, string> = {
  LOW: '#84b9f3',
  MEDIUM: '#338ced',
  HIGH: '#1b64be',
  URGENT: '#0e3d7e',
}

/** Sequential ramp for heatmap intensity; index 0 is "no activity". */
export const HEATMAP_RAMP = ['#eef1f6', '#cce3fd', '#9dc8f7', '#6aabf1', '#338ced', '#1b64be', '#0e3d7e']

/**
 * Trend lines (Analytics: tasks created vs completed). Categorical slots 7 and 6, so they never echo a
 * task-status colour shown on the same page. Validated on #ffffff: CVD ΔE 29.9, normal-vision ΔE 37.4,
 * both ≥ 3:1 contrast.
 */
export const TREND_COLORS = {
  created: '#6a4ce2',
  completed: '#008a17',
} as const
