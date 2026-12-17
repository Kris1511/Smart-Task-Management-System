import { Hammer } from 'lucide-react'
import type { ReactNode } from 'react'
import { Card } from './ui/Card'
import { PageHeader } from './ui/PageHeader'

/**
 * Temporary page body for screens whose backend APIs are not built yet.
 * States which phase delivers the screen instead of showing invented data.
 * Every usage is replaced by the real screen in its phase.
 */
export function UpcomingFeature({
  title,
  description,
  phase,
  planned,
  actions,
  children,
}: {
  title: string
  description: string
  phase: number
  planned: string[]
  actions?: ReactNode
  children?: ReactNode
}) {
  return (
    <div>
      <PageHeader title={title} description={description} actions={actions} />
      {children}
      <Card>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start">
          <div className="w-fit rounded-full bg-brand-50 p-3 text-brand-500" aria-hidden="true">
            <Hammer className="h-5 w-5" />
          </div>
          <div>
            <p className="font-medium text-ink">Arrives in Phase {phase}</p>
            <p className="mt-1 text-sm text-ink-muted">This screen will connect to live data when its API is built. It will include:</p>
            <ul className="mt-3 list-disc space-y-1 pl-5 text-sm text-ink-muted">
              {planned.map((item) => (
                <li key={item}>{item}</li>
              ))}
            </ul>
          </div>
        </div>
      </Card>
    </div>
  )
}
