import { CheckCircle2, CircleDashed, PauseCircle, PlayCircle } from 'lucide-react'
import type { ReactNode } from 'react'
import type { ProjectStatus } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { PROJECT_STATUS_LABELS } from '../../utils/format'

const STYLE: Record<ProjectStatus, { icon: ReactNode; className?: string }> = {
  PLANNING: { icon: <CircleDashed className="h-3.5 w-3.5 text-ink-muted" /> },
  ACTIVE: { icon: <PlayCircle className="h-3.5 w-3.5 text-brand-500" />, className: 'border-brand-200 bg-brand-50' },
  ON_HOLD: { icon: <PauseCircle className="h-3.5 w-3.5 text-serious" />, className: 'border-warning/50 bg-warning/10' },
  COMPLETED: { icon: <CheckCircle2 className="h-3.5 w-3.5 text-good" />, className: 'border-good/30 bg-good/5' },
}

/** Icon + text label: status never relies on colour alone. */
export function ProjectStatusBadge({ status }: { status: ProjectStatus }) {
  const style = STYLE[status]
  return (
    <Badge className={style.className}>
      <span aria-hidden="true">{style.icon}</span>
      {PROJECT_STATUS_LABELS[status]}
    </Badge>
  )
}
