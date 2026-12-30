import { describe, expect, it } from 'vitest'
import { formatClock, formatDuration, hoursTextToMinutes, minutesToHoursText, validateHours } from './duration'

describe('durations', () => {
  it.each([
    [0, '0 min'],
    [40, '< 1 min'],
    [60, '1 min'],
    [2700, '45 min'],
    [3600, '1 h'],
    [12_000, '3 h 20 min'],
    [3599, '1 h'], // rounded up to the full hour, never "60 min"
    [90_000, '25 h'],
  ])('writes %i seconds as "%s"', (seconds, text) => expect(formatDuration(seconds)).toBe(text))

  it('writes a running clock and never a negative one', () => {
    expect(formatClock(3725.9)).toBe('1:02:05')
    expect(formatClock(-3)).toBe('0:00:00') // the computer's clock is a little behind the server's
  })
})

describe('estimates in hours', () => {
  it('gets the same minutes back for every estimate', () => {
    for (let minutes = 1; minutes <= 60_000; minutes++) {
      if (hoursTextToMinutes(minutesToHoursText(minutes)) !== minutes) throw new Error(`${minutes} minutes changed`)
    }
  })

  it('treats an empty field as no estimate and refuses nonsense', () => {
    expect(hoursTextToMinutes(' ')).toBeNull()
    expect(minutesToHoursText(null)).toBe('')
    expect(validateHours('')).toBeUndefined()
    expect(validateHours('0.25')).toBeUndefined()
    expect(validateHours('1000')).toBeUndefined()
    expect(validateHours('0')).toMatch(/enter the hours/i)
    expect(validateHours('-2')).toMatch(/enter the hours/i)
    expect(validateHours('two')).toMatch(/enter the hours/i)
    expect(validateHours('1000.5')).toMatch(/at most 1000/)
  })
})
