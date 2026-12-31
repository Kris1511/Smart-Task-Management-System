import type { AuditAction, AuditEntry, ProjectRole, Role, TaskPriority, TaskStatus } from '../../api/types'
import { formatMinutes } from '../../utils/duration'
import { formatDate, PRIORITY_LABELS, PROJECT_ROLE_LABELS, ROLE_LABELS, STATUS_LABELS } from '../../utils/format'

/** What the audit log records, in the groups of the filter. */
export const AUDIT_GROUPS = [
  {
    label: 'Sign-in',
    actions: {
      SIGNED_IN: 'Signed in',
      SIGN_IN_FAILED: 'Failed sign-in',
      SIGNED_OUT: 'Signed out',
      SESSION_ENDED: 'Session ended from another device',
      SESSION_REUSED: 'Session ended: old key used again',
    },
  },
  {
    label: 'Accounts',
    actions: {
      USER_CREATED: 'Account created',
      USER_UPDATED: 'Account changed',
      USER_ROLE_CHANGED: 'Role changed',
      USER_ACTIVATED: 'Account activated',
      USER_DEACTIVATED: 'Account deactivated',
      PASSWORD_CHANGED: 'Own password changed',
      USER_PASSWORD_RESET: 'Password reset by an administrator',
      PASSWORD_RESET_REQUESTED: 'Link for a new password requested',
      PASSWORD_RESET_BY_EMAIL: 'New password chosen by email link',
      TWO_FACTOR_ENABLED: 'Two-factor sign-in turned on',
      TWO_FACTOR_DISABLED: 'Two-factor sign-in turned off',
    },
  },
  {
    label: 'Projects',
    actions: {
      PROJECT_CREATED: 'Project created',
      PROJECT_UPDATED: 'Project changed',
      PROJECT_ARCHIVED: 'Project archived',
      PROJECT_RESTORED: 'Project restored',
      MEMBER_ADDED: 'Member added',
      MEMBER_ROLE_CHANGED: 'Project role changed',
      MEMBER_REMOVED: 'Member removed',
    },
  },
  {
    label: 'Tasks',
    actions: {
      TASK_CREATED: 'Task created',
      TASK_UPDATED: 'Title or description changed',
      TASK_STATUS_CHANGED: 'Status changed',
      TASK_PRIORITY_CHANGED: 'Priority changed',
      TASK_ASSIGNEE_CHANGED: 'Assignee changed',
      TASK_DUE_DATE_CHANGED: 'Due date changed',
      TASK_ESTIMATE_CHANGED: 'Estimate changed',
      TASK_DEPENDENCY_ADDED: 'Dependency added',
      TASK_DEPENDENCY_REMOVED: 'Dependency removed',
      TASK_DEPENDENCY_OVERRIDDEN: 'Completed although it was waiting',
      TASK_COMMENT_DELETED: 'Comment deleted',
      TASK_DELETED: 'Task deleted',
    },
  },
  {
    label: 'Files',
    actions: { FILE_ADDED: 'File added', FILE_REPLACED: 'File replaced', FILE_DELETED: 'File deleted' },
  },
] as const satisfies readonly { label: string; actions: Partial<Record<AuditAction, string>> }[]

export const ACTION_LABELS = Object.assign({}, ...AUDIT_GROUPS.map((group) => group.actions)) as Record<AuditAction, string>

/** The actions that a value of the filter stands for: a whole group ("group:Tasks"), one action, or all (""). */
export function actionsOf(filter: string): AuditAction[] | undefined {
  if (!filter) return undefined
  const group = AUDIT_GROUPS.find((g) => `group:${g.label}` === filter)
  return group ? (Object.keys(group.actions) as AuditAction[]) : [filter as AuditAction]
}

/** What changed, such as "To do → In progress"; null if the action says it all. */
export function describeChange(e: AuditEntry): string | null {
  const show = valueText(e.action)
  const before = e.oldValue === null ? null : show(e.oldValue)
  const after = e.newValue === null ? null : show(e.newValue)
  switch (e.action) {
    case 'TASK_STATUS_CHANGED':
    case 'TASK_PRIORITY_CHANGED':
    case 'TASK_ASSIGNEE_CHANGED':
    case 'TASK_DUE_DATE_CHANGED':
    case 'TASK_ESTIMATE_CHANGED':
    case 'USER_ROLE_CHANGED':
    case 'MEMBER_ROLE_CHANGED':
      return `${before ?? 'none'} → ${after ?? 'none'}`
    case 'SIGN_IN_FAILED':
      return after && 'Wrong code'
    case 'TASK_COMMENT_DELETED':
      return after && `Written by ${after}`
    default:
      return before && after && before !== after ? `${before} → ${after}` : (after ?? before)
  }
}

function valueText(action: AuditAction): (value: string) => string {
  switch (action) {
    case 'TASK_STATUS_CHANGED':
      return (v) => STATUS_LABELS[v as TaskStatus] ?? v
    case 'TASK_PRIORITY_CHANGED':
      return (v) => PRIORITY_LABELS[v as TaskPriority] ?? v
    case 'TASK_DUE_DATE_CHANGED':
      return (v) => formatDate(v)
    case 'TASK_ESTIMATE_CHANGED':
      return (v) => formatMinutes(Number(v))
    case 'USER_CREATED':
    case 'USER_ROLE_CHANGED':
      return (v) => ROLE_LABELS[v as Role] ?? v
    case 'MEMBER_ADDED':
    case 'MEMBER_ROLE_CHANGED':
    case 'MEMBER_REMOVED':
      return (v) => PROJECT_ROLE_LABELS[v as ProjectRole] ?? v
    default:
      return (v) => v
  }
}
