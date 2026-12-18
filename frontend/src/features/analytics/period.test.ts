import { describe, expect, it } from 'vitest'
import { daysBetween, presetRange, resolvePeriod } from './period'

const TODAY = '2026-12-18'
const resolve = (query: string) => resolvePeriod(new URLSearchParams(query), TODAY)

describe('resolvePeriod', () => {
  it('defaults to the last 30 days, today included', () => {
    expect(resolve('')).toEqual({ preset: '30d', from: '2026-11-19', to: TODAY, error: null })
    expect(resolve('period=nonsense').preset).toBe('30d')
  })

  it('computes presets from today', () => {
    expect(resolve('period=7d')).toMatchObject({ from: '2026-12-12', to: TODAY })
    expect(presetRange('365d', TODAY)).toEqual({ from: '2025-12-19', to: TODAY })
    // Dates in the URL are ignored unless the period is custom.
    expect(resolve('period=90d&from=2020-01-01')).toMatchObject({ from: '2026-09-20', to: TODAY })
  })

  it('accepts a valid custom range', () => {
    expect(resolve('period=custom&from=2026-01-01&to=2026-12-31')).toEqual({
      preset: 'custom',
      from: '2026-01-01',
      to: '2026-12-31',
      error: null,
    })
  })

  it.each([
    ['period=custom&from=2026-01-01', 'Choose a start and an end date.'],
    ['period=custom&from=2026-02-30&to=2026-03-01', 'Enter valid dates.'],
    ['period=custom&from=2026-12-18&to=2026-12-17', 'The start date must be on or before the end date.'],
    ['period=custom&from=2025-01-01&to=2026-01-02', 'Choose a period of at most 366 days.'],
  ])('rejects %s', (query, error) => {
    expect(resolve(query).error).toBe(error)
  })

  it('allows exactly 366 days', () => {
    expect(resolve('period=custom&from=2024-01-01&to=2024-12-31').error).toBeNull()
  })
})

describe('daysBetween', () => {
  it('counts calendar days across a daylight-saving change', () => {
    expect(daysBetween(new Date(2026, 2, 1), new Date(2026, 2, 31))).toBe(31)
    expect(daysBetween(new Date(2026, 9, 20), new Date(2026, 10, 5))).toBe(17)
  })
})
