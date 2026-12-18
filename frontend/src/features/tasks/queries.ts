import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  addTaskComment,
  changeTaskStatus,
  createTask,
  deleteTask,
  getProjectProgress,
  getTask,
  listTaskComments,
  listTaskHistory,
  listTasks,
  updateTask,
} from '../../api/tasks'
import { dashboardKey } from '../dashboard/queries'
import type { CreateTaskInput, TaskInput, TaskQuery, TaskStatus } from '../../api/types'

/** Every task query (lists, details, comments, history, progress) lives under this key. */
export const tasksKey = ['tasks'] as const

export function useTasks(query: TaskQuery, enabled = true) {
  return useQuery({
    queryKey: [...tasksKey, 'list', query],
    queryFn: () => listTasks(query),
    placeholderData: keepPreviousData,
    enabled,
  })
}

/** Disabled for an invalid ID (e.g. /tasks/abc), so no request is sent. */
export function useTask(id: number) {
  return useQuery({
    queryKey: [...tasksKey, 'detail', id],
    queryFn: () => getTask(id),
    enabled: Number.isInteger(id) && id > 0,
  })
}

export function useTaskComments(id: number) {
  return useQuery({ queryKey: [...tasksKey, 'comments', id], queryFn: () => listTaskComments(id) })
}

export function useTaskHistory(id: number) {
  return useQuery({ queryKey: [...tasksKey, 'history', id], queryFn: () => listTaskHistory(id) })
}

/** Progress for the given projects (e.g. the rows of the current projects page). */
export function useProjectProgress(projectIds: number[]) {
  return useQuery({
    queryKey: [...tasksKey, 'progress', projectIds],
    queryFn: () => getProjectProgress(projectIds),
    enabled: projectIds.length > 0,
  })
}

function useTaskMutation<TArgs, TResult>(fn: (args: TArgs) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: tasksKey }),
        queryClient.invalidateQueries({ queryKey: dashboardKey }),
      ]),
  })
}

export const useCreateTask = () => useTaskMutation((input: CreateTaskInput) => createTask(input))
export const useUpdateTask = () => useTaskMutation(({ id, input }: { id: number; input: TaskInput }) => updateTask(id, input))
export const useChangeTaskStatus = () =>
  useTaskMutation(({ id, status }: { id: number; status: TaskStatus }) => changeTaskStatus(id, status))
/**
 * Does not refetch what is on screen: the open detail page would re-request the deleted task (404)
 * before the caller navigates away. Cached lists and progress are dropped, so the next list shows
 * fresh data instead of briefly showing the deleted task.
 */
export function useDeleteTask() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => deleteTask(id),
    onSuccess: () => {
      queryClient.removeQueries({ queryKey: [...tasksKey, 'list'], type: 'inactive' })
      queryClient.removeQueries({ queryKey: [...tasksKey, 'progress'], type: 'inactive' })
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: tasksKey, refetchType: 'none' }),
        queryClient.invalidateQueries({ queryKey: dashboardKey }),
      ])
    },
  })
}
export const useAddComment = () => useTaskMutation(({ id, body }: { id: number; body: string }) => addTaskComment(id, body))
