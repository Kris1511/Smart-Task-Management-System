import type { WeekStart } from '../../utils/devicePreferences'

/**
 * Local-calendar date helpers. Days are built with the local `Date(y, m, d)` constructor, so adding days
 * stays on midnight across daylight-saving changes (unlike adding 24-hour steps).
 */

export type CalendarView = 'month' | 'week' | 'day'

/** "2026-12-18" for the local date of `date`. */
export function toISODate(date: Date): string {
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${m}-${d}`
}

/** Local midnight of an ISO date, or null if it is not a real date. */
export function parseISODate(value: string | null | undefined): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value ?? '')
  if (!match) return null
  const [y, m, d] = [Number(match[1]), Number(match[2]) - 1, Number(match[3])]
  const date = new Date(y, m, d)
  return date.getFullYear() === y && date.getMonth() === m && date.getDate() === d ? date : null
}

export function startOfDay(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate())
}

export function addDays(date: Date, days: number): Date {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate() + days)
}

/** Same day of month where possible (31 Jan + 1 month = 28/29 Feb). */
export function addMonths(date: Date, months: number): Date {
  const target = new Date(date.getFullYear(), date.getMonth() + months, 1)
  const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate()
  return new Date(target.getFullYear(), target.getMonth(), Math.min(date.getDate(), lastDay))
}

export function startOfWeek(date: Date, weekStart: WeekStart): Date {
  const offset = (date.getDay() - weekStart + 7) % 7
  return addDays(startOfDay(date), -offset)
}

export function sameDay(a: Date, b: Date): boolean {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate()
}

/** The days shown for a view: 6 full weeks for a month, 7 days for a week, 1 day for a day. */
export function visibleDays(view: CalendarView, anchor: Date, weekStart: WeekStart): Date[] {
  const first =
    view === 'month'
      ? startOfWeek(new Date(anchor.getFullYear(), anchor.getMonth(), 1), weekStart)
      : view === 'week'
        ? startOfWeek(anchor, weekStart)
        : startOfDay(anchor)
  const count = view === 'month' ? 42 : view === 'week' ? 7 : 1
  return Array.from({ length: count }, (_, i) => addDays(first, i))
}

/** Half-open instant range [from, to) covering the visible days, for `dueFrom` / `dueTo`. */
export function visibleRange(days: Date[]): { dueFrom: string; dueTo: string } {
  return { dueFrom: days[0].toISOString(), dueTo: addDays(days[days.length - 1], 1).toISOString() }
}

/** Moves the anchor by one view-length. */
export function step(view: CalendarView, anchor: Date, direction: 1 | -1): Date {
  if (view === 'month') return addMonths(anchor, direction)
  return addDays(anchor, direction * (view === 'week' ? 7 : 1))
}

/** Weekday names in display order, e.g. Mon … Sun. */
export function weekdayNames(weekStart: WeekStart, locale?: string): { short: string; long: string }[] {
  const shortFormat = new Intl.DateTimeFormat(locale, { weekday: 'short' })
  const longFormat = new Intl.DateTimeFormat(locale, { weekday: 'long' })
  // 2026-01-04 is a Sunday.
  return Array.from({ length: 7 }, (_, i) => {
    const day = new Date(2026, 0, 4 + ((weekStart + i) % 7))
    return { short: shortFormat.format(day), long: longFormat.format(day) }
  })
}

/** "December 2026", "14 – 20 Dec 2026" or "Friday 18 December 2026". */
export function viewTitle(view: CalendarView, anchor: Date, days: Date[], locale?: string): string {
  if (view === 'month') return new Intl.DateTimeFormat(locale, { month: 'long', year: 'numeric' }).format(anchor)
  if (view === 'day') {
    return new Intl.DateTimeFormat(locale, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }).format(anchor)
  }
  const format = new Intl.DateTimeFormat(locale, { day: 'numeric', month: 'short', year: 'numeric' })
  return format.formatRange(days[0], days[days.length - 1])
}
