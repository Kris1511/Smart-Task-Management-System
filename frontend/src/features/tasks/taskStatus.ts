import { ApiError } from '../../api/client'
import { TASK_STATUSES, type Task, type TaskStatus } from '../../api/types'

/** The current status and those the server allows next, in the usual order. */
export function statusChoices(task: Pick<Task, 'status' | 'allowedStatuses'>): TaskStatus[] {
  return TASK_STATUSES.filter((s) => s === task.status || task.allowedStatuses.includes(s))
}

/** The task cannot be done yet because it waits for others. Managers may do it anyway. */
export function isWaitingError(error: unknown): error is ApiError {
  return error instanceof ApiError && error.code === 'WAITING_FOR_TASKS'
}
