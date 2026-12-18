import { describe, expect, it } from 'vitest'
import { filenameFrom } from './reports'

describe('filenameFrom', () => {
  it('reads the server file name', () => {
    expect(filenameFrom('attachment; filename="taskflow-tasks_2026-11-19_2026-12-18.csv"')).toBe('taskflow-tasks_2026-11-19_2026-12-18.csv')
    expect(filenameFrom('attachment; filename=report.csv')).toBe('report.csv')
  })

  it('ignores missing or unsafe names', () => {
    expect(filenameFrom(undefined)).toBeNull()
    expect(filenameFrom('attachment')).toBeNull()
    expect(filenameFrom('attachment; filename="../../etc/passwd"')).toBeNull()
  })
})
