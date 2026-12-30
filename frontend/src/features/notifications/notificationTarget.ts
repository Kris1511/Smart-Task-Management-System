import type { AppNotification } from '../../api/types'

/** The page a notification is about, if it still has one for the reader. */
export function notificationTarget(n: AppNotification): { to: string; label: string } | null {
  if (n.referenceId === null) return null
  switch (n.referenceType) {
    case 'TASK':
      return { to: `/tasks/${n.referenceId}`, label: 'Open task' }
    case 'PROJECT':
      return { to: `/projects/${n.referenceId}`, label: 'Open project' }
    default:
      return null
  }
}
