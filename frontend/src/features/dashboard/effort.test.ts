import { describe, expect, it } from 'vitest'
import { describeEffort, effortRatio } from './effort'

describe('effort', () => {
  it('compares recorded with estimated time', () => {
    expect(effortRatio({ estimatedMinutes: 60, trackedSeconds: 5400 })).toBe(1.5)
    expect(effortRatio({ estimatedMinutes: 0, trackedSeconds: 0 })).toBeNull()
  })

  it('says it in words', () => {
    expect(describeEffort(1.5)).toBe('50% more than estimated')
    expect(describeEffort(0.75)).toBe('25% less than estimated')
    expect(describeEffort(1.004)).toBe('as estimated')
    expect(describeEffort(0.996)).toBe('as estimated')
  })
})
