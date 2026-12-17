import { lazy, Suspense } from 'react'
import { Card } from '../../components/ui/Card'
import { LoadingState } from '../../components/ui/States'

// Code-split: keeps the chart library out of the initial bundle.
const DashboardPage = lazy(() => import('./DashboardPage').then((m) => ({ default: m.DashboardPage })))

export function LazyDashboardPage() {
  return (
    <Suspense
      fallback={
        <Card>
          <LoadingState label="Loading dashboard…" />
        </Card>
      }
    >
      <DashboardPage />
    </Suspense>
  )
}
