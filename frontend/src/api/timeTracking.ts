import { apiClient } from './client'
import type { MyTime, PeriodQuery, TaskTime, TimeEntry, TimeEntryInput, TimeReport } from './types'

/** The caller's running timer, or null (the server answers 204). */
export async function getRunningTimer(): Promise<TimeEntry | null> {
  const response = await apiClient.get<TimeEntry | ''>('/tasks/timer')
  return response.status === 204 || !response.data ? null : response.data
}

/** 409 if a timer is already running. */
export async function startTimer(taskId: number): Promise<TimeEntry> {
  const { data } = await apiClient.post<TimeEntry>(`/tasks/${taskId}/timer`)
  return data
}

export async function stopTimer(): Promise<TimeEntry> {
  const { data } = await apiClient.post<TimeEntry>('/tasks/timer/stop')
  return data
}

export async function getTaskTime(taskId: number): Promise<TaskTime> {
  const { data } = await apiClient.get<TaskTime>(`/tasks/${taskId}/time`)
  return data
}

/** The caller's own entries that start in the period (at most 35 days). */
export async function getMyTime(from: string, to: string): Promise<MyTime> {
  const { data } = await apiClient.get<MyTime>('/tasks/time/mine', { params: { from, to } })
  return data
}

export async function addTimeEntry(taskId: number, input: TimeEntryInput): Promise<TimeEntry> {
  const { data } = await apiClient.post<TimeEntry>(`/tasks/${taskId}/time`, input)
  return data
}

export async function updateTimeEntry(entryId: number, input: TimeEntryInput): Promise<TimeEntry> {
  const { data } = await apiClient.put<TimeEntry>(`/tasks/time/${entryId}`, input)
  return data
}

export async function deleteTimeEntry(entryId: number): Promise<void> {
  await apiClient.delete(`/tasks/time/${entryId}`)
}

/** ADMIN and PROJECT_MANAGER only: time recorded in the projects the caller manages. */
export async function fetchTimeReport(query: PeriodQuery): Promise<TimeReport> {
  const { data } = await apiClient.get<TimeReport>('/reports/time', { params: query })
  return data
}
