import { afterEach, describe, expect, it, vi } from 'vitest'
import { apiClient } from './client'
import { getRunningTimer } from './timeTracking'

vi.unmock('./timeTracking') // replaced in every other test, see src/test/setup.ts

afterEach(() => vi.restoreAllMocks())

describe('getRunningTimer', () => {
  it('turns "204 No Content" into null and returns a running timer as it is', async () => {
    const get = vi.spyOn(apiClient, 'get')
    get.mockResolvedValueOnce({ status: 204, data: '' })
    expect(await getRunningTimer()).toBeNull()
    get.mockResolvedValueOnce({ status: 200, data: { id: 5 } })
    expect(await getRunningTimer()).toEqual({ id: 5 })
    expect(get).toHaveBeenCalledWith('/tasks/timer')
  })
})
