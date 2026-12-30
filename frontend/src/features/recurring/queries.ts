import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { changeRecurringTaskState, createRecurringTask, listRecurringTasks, updateRecurringTask } from '../../api/recurringTasks'
import type { RecurringTaskInput, RecurringTaskQuery } from '../../api/types'
import { dashboardKey } from '../dashboard/queries'
import { tasksKey } from '../tasks/queries'

/** Under the tasks key, so task and project changes refresh the rules too. */
const recurringKey = [...tasksKey, 'recurring'] as const

export function useRecurringTasks(query: RecurringTaskQuery) {
  return useQuery({
    queryKey: [...recurringKey, query],
    queryFn: () => listRecurringTasks(query),
    placeholderData: keepPreviousData,
  })
}

function useRecurringMutation<TArgs, TResult>(fn: (args: TArgs) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    // A rule whose first date has come creates its task at once.
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: tasksKey }),
        queryClient.invalidateQueries({ queryKey: dashboardKey }),
      ]),
  })
}

export const useCreateRecurringTask = () => useRecurringMutation((input: RecurringTaskInput) => createRecurringTask(input))
export const useUpdateRecurringTask = () =>
  useRecurringMutation(({ id, input }: { id: number; input: RecurringTaskInput }) => updateRecurringTask(id, input))
export const useChangeRecurringTaskState = () =>
  useRecurringMutation(({ id, action }: { id: number; action: 'pause' | 'resume' | 'end' }) => changeRecurringTaskState(id, action))
