import { apiClient } from './client'
import type { CreateTaskInput, Page, ProjectProgress, Task, TaskComment, TaskEvent, TaskInput, TaskQuery, TaskStatus } from './types'

/** Tasks in projects the caller can see; archived projects only when filtered by `projectId`. */
export async function listTasks(query: TaskQuery): Promise<Page<Task>> {
  const { data } = await apiClient.get<Page<Task>>('/tasks', { params: query })
  return data
}

export async function getTask(id: number): Promise<Task> {
  const { data } = await apiClient.get<Task>(`/tasks/${id}`)
  return data
}

export async function createTask(input: CreateTaskInput): Promise<Task> {
  const { data } = await apiClient.post<Task>('/tasks', input)
  return data
}

export async function updateTask(id: number, input: TaskInput): Promise<Task> {
  const { data } = await apiClient.put<Task>(`/tasks/${id}`, input)
  return data
}

export async function changeTaskStatus(id: number, status: TaskStatus): Promise<Task> {
  const { data } = await apiClient.patch<Task>(`/tasks/${id}/status`, { status })
  return data
}

/** Soft delete. */
export async function deleteTask(id: number): Promise<void> {
  await apiClient.delete(`/tasks/${id}`)
}

export async function listTaskComments(id: number): Promise<TaskComment[]> {
  const { data } = await apiClient.get<TaskComment[]>(`/tasks/${id}/comments`)
  return data
}

export async function addTaskComment(id: number, body: string): Promise<TaskComment> {
  const { data } = await apiClient.post<TaskComment>(`/tasks/${id}/comments`, { body })
  return data
}

export async function listTaskHistory(id: number): Promise<TaskEvent[]> {
  const { data } = await apiClient.get<TaskEvent[]>(`/tasks/${id}/history`)
  return data
}

/** Task counts for up to 100 projects; projects the caller cannot see are left out. */
export async function getProjectProgress(projectIds: number[]): Promise<ProjectProgress[]> {
  const { data } = await apiClient.get<ProjectProgress[]>('/tasks/progress', { params: { projectIds: projectIds.join(',') } })
  return data
}
