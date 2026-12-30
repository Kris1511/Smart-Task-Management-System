import { apiClient } from './client'
import type { TaskDependencies } from './types'

/** What a task waits for, and what waits for it. */
export async function getTaskDependencies(taskId: number): Promise<TaskDependencies> {
  const { data } = await apiClient.get<TaskDependencies>(`/tasks/${taskId}/dependencies`)
  return data
}

/** From now on `taskId` waits for `predecessorTaskId`, a task of the same project. */
export async function addTaskDependency(taskId: number, predecessorTaskId: number): Promise<TaskDependencies> {
  const { data } = await apiClient.post<TaskDependencies>(`/tasks/${taskId}/dependencies`, { predecessorTaskId })
  return data
}

export async function removeTaskDependency(taskId: number, predecessorTaskId: number): Promise<void> {
  await apiClient.delete(`/tasks/${taskId}/dependencies/${predecessorTaskId}`)
}
