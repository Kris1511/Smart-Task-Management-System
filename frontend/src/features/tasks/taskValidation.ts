import type { TaskInput, TaskPriority, TaskStatus } from '../../api/types'
import { hoursTextToMinutes, validateHours } from '../../utils/duration'
import { dueDateToInstant } from '../../utils/format'

export interface TaskFormValues {
  /** Only used when creating; a task cannot move to another project. */
  projectId: string
  title: string
  description: string
  /** User ID, or '' for unassigned. */
  assigneeUserId: string
  status: TaskStatus
  priority: TaskPriority
  /** Calendar day `YYYY-MM-DD`, or ''. */
  dueDate: string
  /** Hours as typed, e.g. "1.5", or ''. */
  estimate: string
}

export type TaskFormErrors = Partial<Record<keyof TaskFormValues, string>>

/** Mirrors the backend rules; the server remains authoritative (e.g. that the assignee is a member). */
export function validateTask(values: TaskFormValues, creating: boolean): TaskFormErrors {
  const errors: TaskFormErrors = {}
  if (creating && !values.projectId) errors.projectId = 'Choose a project.'
  const title = values.title.trim()
  if (!title) errors.title = 'Title is required.'
  else if (title.length > 200) errors.title = 'Title must be at most 200 characters.'
  if (values.description.trim().length > 5000) errors.description = 'Description must be at most 5000 characters.'
  const estimate = validateHours(values.estimate)
  if (estimate) errors.estimate = estimate
  return errors
}

export function toTaskInput(values: TaskFormValues): TaskInput {
  return {
    title: values.title.trim(),
    description: values.description.trim() || null,
    assigneeUserId: values.assigneeUserId ? Number(values.assigneeUserId) : null,
    status: values.status,
    priority: values.priority,
    dueAt: values.dueDate ? dueDateToInstant(values.dueDate) : null,
    estimatedMinutes: hoursTextToMinutes(values.estimate),
  }
}
