import { describe, expect, it } from 'vitest'
import type { TaskEvent } from '../../api/types'
import { dueDateToInstant, instantToDueDate } from '../../utils/format'
import { describeEvent } from './taskHistory'

function event(type: TaskEvent['type'], oldValue: string | null, newValue: string | null): TaskEvent {
  return { id: 1, type, actor: { id: 1, fullName: 'A' }, oldValue, newValue, createdAt: '2026-12-01T09:00:00Z' }
}

describe('describeEvent', () => {
  it('describes each kind of change in words', () => {
    expect(describeEvent(event('STATUS_CHANGED', 'TODO', 'DONE'))).toBe('changed the status from To do to Done')
    expect(describeEvent(event('PRIORITY_CHANGED', 'LOW', 'URGENT'))).toBe('changed the priority from Low to Urgent')
    expect(describeEvent(event('ASSIGNEE_CHANGED', null, 'Nila'))).toBe('assigned it to Nila')
    expect(describeEvent(event('ASSIGNEE_CHANGED', 'Nila', null))).toBe('unassigned Nila')
    expect(describeEvent(event('ASSIGNEE_CHANGED', 'Nila', 'Kabir'))).toBe('reassigned it from Nila to Kabir')
    expect(describeEvent(event('DUE_DATE_CHANGED', '2027-01-15T18:29:59Z', null))).toBe('removed the due date')
    expect(describeEvent(event('DUE_DATE_CHANGED', null, '2027-01-15T18:29:59Z'))).toMatch(/^set the due date to .*2027/)
    expect(describeEvent(event('DETAILS_CHANGED', null, null))).toBe('edited the title or description')
    expect(describeEvent(event('ESTIMATE_CHANGED', null, '90'))).toBe('estimated 1 h 30 min')
    expect(describeEvent(event('ESTIMATE_CHANGED', '90', '120'))).toBe('changed the estimate from 1 h 30 min to 2 h')
    expect(describeEvent(event('ESTIMATE_CHANGED', '90', null))).toBe('removed the estimate')
    expect(describeEvent(event('DEPENDENCY_ADDED', null, 'Design'))).toBe('made it wait for “Design”')
    expect(describeEvent(event('DEPENDENCY_REMOVED', 'Design', null))).toBe('no longer lets it wait for “Design”')
    expect(describeEvent(event('DEPENDENCY_OVERRIDDEN', null, 'Design, Texts'))).toBe('completed it although it was waiting for: Design, Texts')
    expect(describeEvent(event('COMMENT_DELETED', null, 'Nila'))).toBe('deleted a comment by Nila')
    expect(describeEvent(event('COMMENT_DELETED', null, 'A'))).toBe('deleted their comment')
    expect(describeEvent(event('ATTACHMENT_ADDED', null, 'a.pdf'))).toBe('added the file “a.pdf”')
    expect(describeEvent(event('ATTACHMENT_REPLACED', 'a.pdf', 'b.pdf'))).toBe('replaced the file “a.pdf” with “b.pdf”')
    expect(describeEvent(event('ATTACHMENT_REPLACED', 'a.pdf', 'a.pdf'))).toBe('replaced the file “a.pdf”')
    expect(describeEvent(event('ATTACHMENT_DELETED', 'a.pdf', null))).toBe('deleted the file “a.pdf”')
  })
})

describe('due dates', () => {
  it('store the end of the chosen local day and read back as the same day', () => {
    const instant = dueDateToInstant('2027-01-15')
    expect(instant).toBe(new Date(2027, 0, 15, 23, 59, 59).toISOString())
    expect(instantToDueDate(instant)).toBe('2027-01-15')
  })
})
