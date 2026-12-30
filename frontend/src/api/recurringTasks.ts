import { apiClient } from './client'
import type { Page, RecurringTask, RecurringTaskInput, RecurringTaskQuery } from './types'

/** Rules in the projects the caller can see. */
export async function listRecurringTasks(query: RecurringTaskQuery): Promise<Page<RecurringTask>> {
  const { data } = await apiClient.get<Page<RecurringTask>>('/tasks/recurring', { params: query })
  return data
}

export async function createRecurringTask(input: RecurringTaskInput): Promise<RecurringTask> {
  const { data } = await apiClient.post<RecurringTask>('/tasks/recurring', input)
  return data
}

/** Changes future tasks; those already created stay as they are. */
export async function updateRecurringTask(id: number, input: RecurringTaskInput): Promise<RecurringTask> {
  const { data } = await apiClient.put<RecurringTask>(`/tasks/recurring/${id}`, input)
  return data
}

/** `end` is for good; `resume` continues with the next date from today on. */
export async function changeRecurringTaskState(id: number, action: 'pause' | 'resume' | 'end'): Promise<RecurringTask> {
  const { data } = await apiClient.post<RecurringTask>(`/tasks/recurring/${id}/${action}`)
  return data
}
