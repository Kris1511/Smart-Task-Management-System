import { lazy, Suspense, type ReactNode } from 'react'
import { Card } from '../../components/ui/Card'
import { LoadingState } from '../../components/ui/States'

// Code-split: the task screens load on first visit, keeping the initial bundle small.
const TasksPage = lazy(() => import('./TasksPage').then((m) => ({ default: m.TasksPage })))
const TaskDetailPage = lazy(() => import('./TaskDetailPage').then((m) => ({ default: m.TaskDetailPage })))

function Loading({ children }: { children: ReactNode }) {
  return (
    <Suspense
      fallback={
        <Card>
          <LoadingState label="Loading tasks…" />
        </Card>
      }
    >
      {children}
    </Suspense>
  )
}

export function LazyTasksPage({ mine = false }: { mine?: boolean }) {
  return (
    <Loading>
      <TasksPage mine={mine} />
    </Loading>
  )
}

export function LazyTaskDetailPage() {
  return (
    <Loading>
      <TaskDetailPage />
    </Loading>
  )
}
