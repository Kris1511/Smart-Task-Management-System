import type { TaskEvent, TaskPriority, TaskStatus } from '../../api/types'
import { formatDate, PRIORITY_LABELS, STATUS_LABELS } from '../../utils/format'

/** Sentence fragment after the actor's name, e.g. "changed the status from To do to In progress". */
export function describeEvent(e: TaskEvent): string {
  const status = (v: string | null) => (v ? (STATUS_LABELS[v as TaskStatus] ?? v) : 'none')
  const priority = (v: string | null) => (v ? (PRIORITY_LABELS[v as TaskPriority] ?? v) : 'none')
  switch (e.type) {
    case 'CREATED':
      return 'created the task'
    case 'DETAILS_CHANGED':
      return 'edited the title or description'
    case 'STATUS_CHANGED':
      return `changed the status from ${status(e.oldValue)} to ${status(e.newValue)}`
    case 'PRIORITY_CHANGED':
      return `changed the priority from ${priority(e.oldValue)} to ${priority(e.newValue)}`
    case 'ASSIGNEE_CHANGED':
      if (!e.oldValue) return `assigned it to ${e.newValue}`
      if (!e.newValue) return `unassigned ${e.oldValue}`
      return `reassigned it from ${e.oldValue} to ${e.newValue}`
    case 'DUE_DATE_CHANGED':
      if (!e.newValue) return 'removed the due date'
      if (!e.oldValue) return `set the due date to ${formatDate(e.newValue)}`
      return `moved the due date from ${formatDate(e.oldValue)} to ${formatDate(e.newValue)}`
    case 'DELETED':
      return 'deleted the task'
  }
}
