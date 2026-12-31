import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  addTimeEntry,
  deleteTimeEntry,
  fetchTimeReport,
  getMyTime,
  getRunningTimer,
  getTaskTime,
  startTimer,
  stopTimer,
  updateTimeEntry,
} from '../../api/timeTracking'
import type { PeriodQuery, TimeEntryInput } from '../../api/types'
import { dashboardKey } from '../dashboard/queries'

/** The timer, the time of tasks, one's own weeks and the time report. */
export const timeKey = ['time'] as const

/** The timer may be started or stopped in another tab or on another device. */
const TIMER_POLL_MS = 60_000

/** The signed-in person's running timer, or null. */
export function useRunningTimer() {
  return useQuery({
    queryKey: [...timeKey, 'timer'],
    queryFn: getRunningTimer,
    refetchInterval: TIMER_POLL_MS,
    refetchIntervalInBackground: false,
  })
}

export function useTaskTime(taskId: number) {
  return useQuery({ queryKey: [...timeKey, 'task', taskId], queryFn: () => getTaskTime(taskId) })
}

/** Instants, at most 35 days apart. */
export function useMyTime(from: string, to: string) {
  return useQuery({
    queryKey: [...timeKey, 'mine', from, to],
    queryFn: () => getMyTime(from, to),
    placeholderData: keepPreviousData,
  })
}

/** Disabled while the period is invalid (`query` null). */
export function useTimeReport(query: PeriodQuery | null) {
  return useQuery({
    queryKey: [...timeKey, 'report', query],
    queryFn: () => fetchTimeReport(query!),
    enabled: query !== null,
    placeholderData: keepPreviousData,
  })
}

function useTimeMutation<TArgs, TResult>(fn: (args: TArgs) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    // Also after a failure: "a timer is already running" means that what is on screen is out of date.
    onSettled: () => {
      // Reports and the dashboard compare recorded time with estimates. Nobody has to wait for them.
      void queryClient.invalidateQueries({ queryKey: dashboardKey })
      return queryClient.invalidateQueries({ queryKey: timeKey })
    },
  })
}

export const useStopTimer = () => useTimeMutation(() => stopTimer())
/** `stopRunning`: first stops the timer that runs on another task. */
export const useStartTimer = () =>
  useTimeMutation(async ({ taskId, stopRunning }: { taskId: number; stopRunning?: boolean }) => {
    if (stopRunning) await stopTimer()
    return startTimer(taskId)
  })
/** A new entry on `taskId`, or changes to the entry `entryId`. */
export const useSaveTimeEntry = () =>
  useTimeMutation(({ target, input }: { target: { taskId: number } | { entryId: number }; input: TimeEntryInput }) =>
    'entryId' in target ? updateTimeEntry(target.entryId, input) : addTimeEntry(target.taskId, input),
  )
export const useDeleteTimeEntry = () => useTimeMutation((entryId: number) => deleteTimeEntry(entryId))
