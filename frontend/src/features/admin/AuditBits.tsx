import { Link } from 'react-router'
import type { AuditEntry, AuditPerson } from '../../api/types'

/** Who did it. */
export function AuditWho({ entry }: { entry: AuditEntry }) {
  if (entry.actor) return <>{personName(entry.actor)}</>
  return <span className="text-ink-muted">{entry.action === 'SIGN_IN_FAILED' ? 'Unknown' : 'System'}</span>
}

function personName(person: AuditPerson): string {
  return person.name ?? `User ${person.id}`
}

/** What it was done to, as a link if it can be opened. */
export function AuditSubject({ entry }: { entry: AuditEntry }) {
  const { subjectType, subjectId, affectedUser } = entry
  if (subjectId === null) return <span className="text-ink-muted">An address without an account</span>
  const name = entry.subjectName ?? `${subjectType.toLowerCase()} ${subjectId}`
  const target = subjectType === 'TASK' ? `/tasks/${subjectId}` : subjectType === 'PROJECT' ? `/projects/${subjectId}` : null
  return (
    <>
      {target && entry.action !== 'TASK_DELETED' ? (
        <Link to={target} className="break-words font-medium text-brand-600 hover:underline">
          {name}
        </Link>
      ) : (
        <span className="break-words">{name}</span>
      )}
      {affectedUser && <span className="block text-xs text-ink-muted">{personName(affectedUser)}</span>}
    </>
  )
}
