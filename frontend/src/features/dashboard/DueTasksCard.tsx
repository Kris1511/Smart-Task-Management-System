import { Link } from 'react-router'
import type { DueTasks } from '../../api/types'
import { Card, CardHeader } from '../../components/ui/Card'
import { DueDate } from '../tasks/TaskBits'

/** The first few unfinished tasks of a list, by due date. */
export function DueTasksCard({
  id,
  title,
  subtitle,
  list,
  empty,
  allTasks,
  showAssignee = true,
  className,
}: {
  id: string
  title: string
  subtitle: string
  list: DueTasks
  empty: string
  /** Where all of them are listed. */
  allTasks: string
  showAssignee?: boolean
  className?: string
}) {
  const more = list.total - list.tasks.length
  return (
    <Card className={className} aria-labelledby={`${id}-title`}>
      <CardHeader
        titleId={`${id}-title`}
        title={title}
        subtitle={subtitle}
        actions={
          <Link to={allTasks} aria-label={`See all: ${title}`} className="text-sm font-medium text-brand-600 hover:underline">
            See all
          </Link>
        }
      />
      {list.tasks.length === 0 ? (
        <p className="py-6 text-center text-sm text-ink-muted">{empty}</p>
      ) : (
        <ul aria-label={title}>
          {list.tasks.map((task) => (
            <li key={task.id} className="border-b border-line py-2.5 first:pt-0 last:border-0">
              <Link to={`/tasks/${task.id}`} className="text-sm font-medium break-words text-ink hover:text-brand-600 hover:underline">
                {task.title}
              </Link>
              <div className="mt-0.5 flex items-center justify-between gap-3 text-xs text-ink-muted">
                <span className="truncate">
                  {task.projectName}
                  {showAssignee && ` · ${task.assigneeName ?? 'Unassigned'}`}
                </span>
                <span className="shrink-0">
                  <DueDate task={task} />
                </span>
              </div>
            </li>
          ))}
        </ul>
      )}
      {more > 0 && <p className="mt-2 text-xs text-ink-muted">and {more} more</p>}
    </Card>
  )
}
