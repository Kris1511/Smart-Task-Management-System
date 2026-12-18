import { addDays, parseISODate, toISODate } from '../calendar/calendarDates'

/** Preset periods end today, in the viewer's time zone. */
export const PERIOD_PRESETS = [
  { value: '7d', label: 'Last 7 days', days: 7 },
  { value: '30d', label: 'Last 30 days', days: 30 },
  { value: '90d', label: 'Last 90 days', days: 90 },
  { value: '365d', label: 'Last 12 months', days: 365 },
] as const

export type PeriodPreset = (typeof PERIOD_PRESETS)[number]['value'] | 'custom'

export const DEFAULT_PRESET: PeriodPreset = '30d'
/** Same limit as the server. */
export const MAX_PERIOD_DAYS = 366

export interface Period {
  preset: PeriodPreset
  /** `YYYY-MM-DD`, inclusive. Empty when a custom date is missing. */
  from: string
  to: string
  /** Why the custom range cannot be used; no request is sent while it is set. */
  error: string | null
}

/** Inclusive number of calendar days between two local dates. */
export function daysBetween(from: Date, to: Date): number {
  // Round: a daylight-saving change makes one day 23 or 25 hours long.
  return Math.round((to.getTime() - from.getTime()) / 86_400_000) + 1
}

/** The dates a preset covers, ending on `today`. */
export function presetRange(preset: Exclude<PeriodPreset, 'custom'>, today: string): { from: string; to: string } {
  const days = PERIOD_PRESETS.find((p) => p.value === preset)?.days ?? 30
  const end = parseISODate(today) ?? new Date()
  return { from: toISODate(addDays(end, -(days - 1))), to: toISODate(end) }
}

/** Reads `period`, `from` and `to` from the URL. Unknown values fall back to the default preset. */
export function resolvePeriod(params: URLSearchParams, today: string): Period {
  const raw = params.get('period')
  if (raw !== 'custom') {
    const preset = PERIOD_PRESETS.some((p) => p.value === raw) ? (raw as PeriodPreset) : DEFAULT_PRESET
    return { preset, ...presetRange(preset as Exclude<PeriodPreset, 'custom'>, today), error: null }
  }

  const from = params.get('from') ?? ''
  const to = params.get('to') ?? ''
  const start = parseISODate(from)
  const end = parseISODate(to)
  let error: string | null = null
  if (!from || !to) error = 'Choose a start and an end date.'
  else if (!start || !end) error = 'Enter valid dates.'
  else if (start > end) error = 'The start date must be on or before the end date.'
  else if (daysBetween(start, end) > MAX_PERIOD_DAYS) error = `Choose a period of at most ${MAX_PERIOD_DAYS} days.`
  return { preset: 'custom', from, to, error }
}
