import { AlertOctagon, AlertTriangle, CheckCircle2, CircleDashed } from 'lucide-react'
import type { ReactNode } from 'react'
import type { TaskPriority, TaskStatus, WorkloadStatus } from '../../api/types'
import { PRIORITY_COLORS, STATUS_COLORS } from '../../config/chartColors'
import { cn } from '../../utils/cn'
import { PRIORITY_LABELS, STATUS_LABELS, WORKLOAD_LABELS } from '../../utils/format'

export function Badge({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <span
      className={cn(
        'inline-flex items-center gap-1.5 rounded-full border border-line bg-surface px-2.5 py-0.5 text-xs font-medium text-ink whitespace-nowrap',
        className,
      )}
    >
      {children}
    </span>
  )
}

/** Colour swatch + text label — identity never relies on colour alone. */
function Swatch({ color }: { color: string }) {
  return <span aria-hidden="true" className="h-2 w-2 shrink-0 rounded-full" style={{ backgroundColor: color }} />
}

export function StatusBadge({ status }: { status: TaskStatus }) {
  return (
    <Badge>
      <Swatch color={STATUS_COLORS[status]} />
      {STATUS_LABELS[status]}
    </Badge>
  )
}

export function PriorityBadge({ priority }: { priority: TaskPriority }) {
  return (
    <Badge>
      <Swatch color={PRIORITY_COLORS[priority]} />
      {PRIORITY_LABELS[priority]}
    </Badge>
  )
}

const WORKLOAD_STYLE: Record<WorkloadStatus, { icon: ReactNode; className: string }> = {
  LIGHT: { icon: <CircleDashed className="h-3.5 w-3.5 text-ink-muted" />, className: '' },
  BALANCED: { icon: <CheckCircle2 className="h-3.5 w-3.5 text-good" />, className: 'border-good/30 bg-good/5' },
  HIGH: { icon: <AlertTriangle className="h-3.5 w-3.5 text-serious" />, className: 'border-warning/50 bg-warning/10' },
  OVERLOADED: {
    icon: <AlertOctagon className="h-3.5 w-3.5 text-critical" />,
    className: 'border-critical/30 bg-critical/5',
  },
}

/** Workload uses the reserved status palette, always with an icon and a label. */
export function WorkloadBadge({ status }: { status: WorkloadStatus }) {
  const style = WORKLOAD_STYLE[status]
  return (
    <Badge className={style.className}>
      <span aria-hidden="true">{style.icon}</span>
      {WORKLOAD_LABELS[status]}
    </Badge>
  )
}
