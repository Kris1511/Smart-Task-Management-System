import { describe, expect, it } from 'vitest'
import { addMonths, parseISODate, step, startOfWeek, toISODate, visibleDays, visibleRange, weekdayNames } from './calendarDates'

const d = (iso: string) => parseISODate(iso)!

describe('calendarDates', () => {
  it('parses only real dates', () => {
    expect(toISODate(d('2026-12-18'))).toBe('2026-12-18')
    expect(parseISODate('2026-02-30')).toBeNull()
    expect(parseISODate('18/12/2026')).toBeNull()
    expect(parseISODate(null)).toBeNull()
  })

  it('starts weeks on Monday or Sunday', () => {
    // 2026-12-18 is a Friday.
    expect(toISODate(startOfWeek(d('2026-12-18'), 1))).toBe('2026-12-14')
    expect(toISODate(startOfWeek(d('2026-12-18'), 0))).toBe('2026-12-13')
    expect(toISODate(startOfWeek(d('2026-12-13'), 1))).toBe('2026-12-07') // a Sunday, Monday-start week
  })

  it('shows six full weeks for a month', () => {
    const days = visibleDays('month', d('2026-12-18'), 1)
    expect(days).toHaveLength(42)
    expect(toISODate(days[0])).toBe('2026-11-30')
    expect(toISODate(days[41])).toBe('2027-01-10')
  })

  it('covers the visible days with a half-open range from local midnight', () => {
    const days = visibleDays('week', d('2026-12-18'), 1)
    const range = visibleRange(days)
    expect(new Date(range.dueFrom).getTime()).toBe(d('2026-12-14').getTime())
    expect(new Date(range.dueTo).getTime()).toBe(d('2026-12-21').getTime())
  })

  it('keeps whole days across daylight-saving changes', () => {
    // Every visible day is a local midnight whatever the zone's DST rules.
    for (const day of visibleDays('month', d('2026-03-15'), 1).concat(visibleDays('month', d('2026-10-25'), 1))) {
      expect(day.getHours()).toBe(0)
    }
  })

  it('steps by month (clamping the day), week and day', () => {
    expect(toISODate(addMonths(d('2027-01-31'), 1))).toBe('2027-02-28')
    expect(toISODate(step('month', d('2026-12-18'), -1))).toBe('2026-11-18')
    expect(toISODate(step('week', d('2026-12-18'), 1))).toBe('2026-12-25')
    expect(toISODate(step('day', d('2026-12-31'), 1))).toBe('2027-01-01')
  })

  it('names weekdays in display order', () => {
    expect(weekdayNames(1, 'en-GB').map((w) => w.short)).toEqual(['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'])
    expect(weekdayNames(0, 'en-GB')[0].long).toBe('Sunday')
  })
})
