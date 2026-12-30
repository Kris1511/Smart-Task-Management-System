import { apiClient } from './client'
import type {
  CommentVersion,
  CreateTaskInput,
  Page,
  ProjectProgress,
  Task,
  TaskComment,
  TaskEvent,
  TaskQuery,
  TaskStatus,
  UpdateTaskInput,
} from './types'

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

export async function updateTask(id: number, input: UpdateTaskInput): Promise<Task> {
  const { data } = await apiClient.put<Task>(`/tasks/${id}`, input)
  return data
}

/** `overrideDependencies`: managers only — done, although the task still waits for others. */
export async function changeTaskStatus(id: number, status: TaskStatus, overrideDependencies?: boolean): Promise<Task> {
  const { data } = await apiClient.patch<Task>(`/tasks/${id}/status`, { status, overrideDependencies })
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

/** The author only. */
export async function editTaskComment(taskId: number, commentId: number, body: string): Promise<TaskComment> {
  const { data } = await apiClient.put<TaskComment>(`/tasks/${taskId}/comments/${commentId}`, { body })
  return data
}

/** The author and the project's managers. */
export async function deleteTaskComment(taskId: number, commentId: number): Promise<void> {
  await apiClient.delete(`/tasks/${taskId}/comments/${commentId}`)
}

/** Earlier texts of a comment, newest first. */
export async function listCommentVersions(taskId: number, commentId: number): Promise<CommentVersion[]> {
  const { data } = await apiClient.get<CommentVersion[]>(`/tasks/${taskId}/comments/${commentId}/versions`)
  return data
}

/** Gives several unfinished tasks (at most 50) to one person: all of them or none. */
export async function reassignTasks(taskIds: number[], assigneeUserId: number): Promise<Task[]> {
  const { data } = await apiClient.post<Task[]>('/tasks/reassign', { taskIds, assigneeUserId })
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
