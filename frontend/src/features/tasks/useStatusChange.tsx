import { useState } from 'react'
import { ApiError } from '../../api/client'
import type { Task, TaskStatus } from '../../api/types'
import { CompleteAnywayDialog } from './CompleteAnywayDialog'
import { useChangeTaskStatus } from './queries'
import { isWaitingError } from './taskStatus'

interface Waiting {
  task: Task
  status: TaskStatus
  message: string
}

/**
 * Changes a task's status. If it still waits for other tasks, a manager is asked whether to complete it anyway: render
 * `dialog` somewhere. `change` resolves once the change is saved and shown, or refused.
 */
export function useStatusChange({ onChanged, onFailed }: { onChanged?: (task: Task, status: TaskStatus) => void; onFailed: (task: Task, message: string) => void }) {
  const mutation = useChangeTaskStatus()
  const [waiting, setWaiting] = useState<Waiting | null>(null)

  const change = async (task: Task, status: TaskStatus, override = false): Promise<void> => {
    try {
      await mutation.mutateAsync({ id: task.id, status, override })
      setWaiting(null)
      onChanged?.(task, status)
    } catch (e) {
      if (!override && task.canEdit && isWaitingError(e)) {
        setWaiting({ task, status, message: e.message })
        return
      }
      setWaiting(null)
      onFailed(task, e instanceof ApiError ? e.message : 'Could not change the status.')
    }
  }

  const dialog = waiting && (
    <CompleteAnywayDialog
      message={waiting.message}
      loading={mutation.isPending}
      onConfirm={() => void change(waiting.task, waiting.status, true)}
      onCancel={() => setWaiting(null)}
    />
  )

  return { change, isPending: mutation.isPending, dialog }
}
