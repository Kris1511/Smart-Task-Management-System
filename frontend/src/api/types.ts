/**
 * API contract types shared across the frontend.
 * These mirror docs/API_CONTRACTS.md — update both together.
 */

export const ROLES = ['ADMIN', 'PROJECT_MANAGER', 'EMPLOYEE'] as const
export type Role = (typeof ROLES)[number]

export const TASK_STATUSES = ['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE', 'BLOCKED'] as const
export type TaskStatus = (typeof TASK_STATUSES)[number]

export const TASK_PRIORITIES = ['LOW', 'MEDIUM', 'HIGH', 'URGENT'] as const
export type TaskPriority = (typeof TASK_PRIORITIES)[number]

/** Public view of an account. The backend never returns password hashes. */
export interface User {
  id: number
  fullName: string
  email: string
  role: Role
  jobTitle: string | null
  active: boolean
  /** Signing in also needs a code sent by email. */
  twoFactorEnabled: boolean
  createdAt: string
  updatedAt: string
}

// ---------------------------------------------------------------------------
// User management — /api/users (ADMIN only)
// ---------------------------------------------------------------------------

export const USER_SORTS = ['fullName', 'email', 'role', 'createdAt', 'active'] as const
export type UserSortField = (typeof USER_SORTS)[number]

export interface UserQuery {
  q?: string
  role?: Role
  active?: boolean
  page: number
  size: number
  /** `field,asc|desc` */
  sort?: `${UserSortField},${'asc' | 'desc'}`
}

export interface CreateUserRequest {
  fullName: string
  email: string
  password: string
  role: Role
  jobTitle?: string
}

/** Partial update: omitted fields are unchanged; an empty jobTitle clears it. */
export interface UpdateUserRequest {
  fullName?: string
  role?: Role
  jobTitle?: string
  active?: boolean
}

export interface LoginRequest {
  email: string
  password: string
}

export interface LoginResponse {
  accessToken: string
  tokenType: 'Bearer'
  /** Seconds until the access token expires. */
  expiresIn: number
  user: User
}

/** The password was right; a code was sent by email and has to be shown together with `challenge`. */
export interface TwoFactorChallenge {
  challenge: string
  /** Seconds the code is valid. */
  expiresIn: number
  /** Seconds until another code can be sent. */
  resendIn: number
  resendsLeft: number
}

/** A place where the person is signed in. What is unknown is null. */
export interface AccountSession {
  id: string
  /** Such as "Firefox on Windows", as the browser reports it. */
  device: string | null
  ipAddress: string | null
  signedInAt: string | null
  lastActiveAt: string
  /** The session of this browser. */
  current: boolean
}

/** CODE_NOT_ENTERED: the password was right, but no code was entered (yet). */
export type SignInResult = 'SIGNED_IN' | 'WRONG_PASSWORD' | 'ACCOUNT_INACTIVE' | 'CODE_NOT_ENTERED' | 'WRONG_CODE'

export type SessionEndReason = 'LOGOUT' | 'REUSE_DETECTED' | 'ADMIN' | 'PASSWORD_CHANGED' | 'ENDED_BY_USER'

/** An attempt to sign in, and how its session ended, if somebody ended it. */
export interface SignInRecord {
  id: number
  occurredAt: string
  result: SignInResult
  ipAddress: string | null
  device: string | null
  endedAt: string | null
  endReason: SessionEndReason | null
  current: boolean
}

/** Standard error body returned by every backend service (SRS §8). */
export interface ApiErrorBody {
  timestamp: string
  status: number
  error: string
  message: string
  path: string
  requestId?: string
  fieldErrors?: Array<{ field: string; message: string }>
}

/** Paged list response (Appendix B: page, size, sort → totalElements, totalPages). */
export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

// ---------------------------------------------------------------------------
// Projects — /api/projects (FR-03, FR-04)
// ---------------------------------------------------------------------------

export const PROJECT_STATUSES = ['PLANNING', 'ACTIVE', 'ON_HOLD', 'COMPLETED'] as const
export type ProjectStatus = (typeof PROJECT_STATUSES)[number]

export const PROJECT_ROLES = ['OWNER', 'MANAGER', 'MEMBER'] as const
export type ProjectRole = (typeof PROJECT_ROLES)[number]

export const PROJECT_SORTS = ['name', 'status', 'startDate', 'endDate', 'createdAt', 'updatedAt'] as const
export type ProjectSortField = (typeof PROJECT_SORTS)[number]

export interface PersonRef {
  id: number
  fullName: string
}

/** A project as seen by the current user. Dates are calendar dates (`YYYY-MM-DD`). */
export interface Project {
  id: number
  name: string
  description: string | null
  status: ProjectStatus
  startDate: string | null
  endDate: string | null
  owner: PersonRef
  memberCount: number
  /** Null when the caller is not a member (an admin viewing any project). */
  myRole: ProjectRole | null
  /** Whether the caller may edit, archive and manage members — decided by the server. */
  canManage: boolean
  archived: boolean
  archivedAt: string | null
  createdAt: string
  updatedAt: string
  /** Sent back when saving the form, so that nobody overwrites a change they have not seen (409). */
  version: number
}

export interface ProjectQuery {
  q?: string
  status?: ProjectStatus
  archived?: boolean
  page: number
  size: number
  sort?: `${ProjectSortField},${'asc' | 'desc'}`
}

export interface ProjectInput {
  name: string
  description: string | null
  status: ProjectStatus
  startDate: string | null
  endDate: string | null
}

export interface UpdateProjectInput extends ProjectInput {
  /** The version the form was opened with. */
  version: number
}

export interface ProjectMember {
  userId: number
  fullName: string
  email: string | null
  jobTitle: string | null
  /** Account role; null if the user record could not be found. */
  role: Role | null
  active: boolean
  projectRole: ProjectRole
  joinedAt: string
}

/** Active user from the people picker (`GET /api/directory/users`, ADMIN and PROJECT_MANAGER). */
export interface DirectoryUser {
  id: number
  fullName: string
  email: string
  jobTitle: string | null
  role: Role
  active: boolean
}

// ---------------------------------------------------------------------------
// Tasks — /api/tasks
// ---------------------------------------------------------------------------

export const TASK_SORTS = ['dueAt', 'priority', 'status', 'title', 'createdAt', 'updatedAt'] as const
export type TaskSortField = (typeof TASK_SORTS)[number]

export interface ProjectSummary {
  id: number
  name: string
}

/** A task as seen by the current user. Timestamps are UTC ISO strings. */
export interface Task {
  id: number
  project: ProjectSummary
  title: string
  description: string | null
  status: TaskStatus
  priority: TaskPriority
  assignee: PersonRef | null
  reporter: PersonRef
  dueAt: string | null
  /** Due in the past and not done — computed by the server. */
  overdue: boolean
  estimatedMinutes: number | null
  /** Unfinished tasks this one waits for; 0 once it is done itself. */
  openDependencies: number
  /** The recurring task that created this one. */
  recurringTaskId: number | null
  /** Set while the status is DONE. */
  completedAt: string | null
  createdAt: string
  updatedAt: string
  /** Sent back when saving the form, so that nobody overwrites a change they have not seen (409). */
  version: number
  /** Tasks of an archived project are read-only. */
  projectArchived: boolean
  /** What the caller may do — decided by the server, which checks again on every write. */
  canEdit: boolean
  canChangeStatus: boolean
  /** What the caller may change the status to; empty if they may not change it. */
  allowedStatuses: TaskStatus[]
  canComment: boolean
}

export interface TaskQuery {
  q?: string
  projectId?: number
  status?: TaskStatus
  priority?: TaskPriority
  /** "me", "unassigned" or a user ID. */
  assignee?: string
  dueFrom?: string
  dueTo?: string
  overdue?: boolean
  /** Only tasks that are not done. */
  open?: boolean
  page: number
  size: number
  sort?: `${TaskSortField},${'asc' | 'desc'}`
}

/** Editable fields. A null assignee, description, due date or estimate clears it. */
export interface TaskInput {
  title: string
  description: string | null
  assigneeUserId: number | null
  status: TaskStatus
  priority: TaskPriority
  dueAt: string | null
  estimatedMinutes: number | null
}

export interface UpdateTaskInput extends TaskInput {
  /** The version the form was opened with. */
  version: number
  /** Managers only: done, although the task still waits for others. */
  overrideDependencies?: boolean
}

export interface CreateTaskInput extends TaskInput {
  projectId: number
}

export interface TaskComment {
  id: number
  author: PersonRef
  body: string
  createdAt: string
  /** Null if the text was never changed. Earlier texts: `listCommentVersions`. */
  editedAt: string | null
  /** The people addressed with "@Full Name" in the text. */
  mentions: { userId: number; name: string }[]
  canEdit: boolean
  canDelete: boolean
}

/** An earlier text of a comment. */
export interface CommentVersion {
  body: string
  writtenAt: string
}

export const TASK_EVENT_TYPES = [
  'CREATED',
  'DETAILS_CHANGED',
  'STATUS_CHANGED',
  'PRIORITY_CHANGED',
  'ASSIGNEE_CHANGED',
  'DUE_DATE_CHANGED',
  'ESTIMATE_CHANGED',
  'DEPENDENCY_ADDED',
  'DEPENDENCY_REMOVED',
  'DEPENDENCY_OVERRIDDEN',
  'COMMENT_DELETED',
  'ATTACHMENT_ADDED',
  'ATTACHMENT_REPLACED',
  'ATTACHMENT_DELETED',
  'DELETED',
] as const
export type TaskEventType = (typeof TASK_EVENT_TYPES)[number]

/**
 * A history entry. Values: status / priority names, ISO instants (due date), assignee names, minutes (estimate), task
 * titles (dependencies), the comment's author or file names; null means "none".
 */
export interface TaskEvent {
  id: number
  type: TaskEventType
  actor: PersonRef
  oldValue: string | null
  newValue: string | null
  createdAt: string
}

/** Another task of the same project, in a list of dependencies. */
export interface TaskLink {
  id: number
  title: string
  status: TaskStatus
  assignee: PersonRef | null
  dueAt: string | null
}

export interface TaskDependencies {
  /** Must be done first. */
  waitsFor: TaskLink[]
  /** Wait for this one. */
  neededBy: TaskLink[]
}

// ---------------------------------------------------------------------------
// Files — /api/tasks/{id}/attachments, /api/projects/{id}/attachments
// ---------------------------------------------------------------------------

export type AttachmentType = 'PDF' | 'DOC' | 'DOCX' | 'XLS' | 'XLSX' | 'PNG' | 'JPG'

export interface Attachment {
  id: number
  fileName: string
  type: AttachmentType
  /** Bytes. */
  size: number
  uploadedBy: PersonRef
  uploadedAt: string
  /** Whether the caller may replace and delete it. */
  canChange: boolean
}

// ---------------------------------------------------------------------------
// Recurring tasks — /api/tasks/recurring. Dates are calendar dates in the rule's time zone.
// ---------------------------------------------------------------------------

export const RECURRENCE_FREQUENCIES = ['DAILY', 'WEEKLY', 'MONTHLY'] as const
export type RecurrenceFrequency = (typeof RECURRENCE_FREQUENCIES)[number]
export type RecurringTaskStatus = 'ACTIVE' | 'PAUSED' | 'ENDED'

/** A rule that creates a task again and again. */
export interface RecurringTask {
  id: number
  project: ProjectSummary
  title: string
  description: string | null
  assignee: PersonRef | null
  priority: TaskPriority
  estimatedMinutes: number | null
  frequency: RecurrenceFrequency
  /** Every how many days, weeks or months. */
  interval: number
  startDate: string
  endDate: string | null
  timeZone: string
  /** Each task is created this many days before it is due. */
  createDaysBefore: number
  status: RecurringTaskStatus
  /** Due date of the next task; null while paused and after the end. */
  nextDate: string | null
  nextRunAt: string | null
  createdBy: PersonRef
  version: number
  canEdit: boolean
}

export interface RecurringTaskInput {
  /** Used when creating; a rule cannot move to another project. */
  projectId: number
  title: string
  description: string | null
  assigneeUserId: number | null
  priority: TaskPriority
  estimatedMinutes: number | null
  frequency: RecurrenceFrequency
  interval: number
  startDate: string
  endDate: string | null
  timeZone: string
  createDaysBefore: number
  /** When changing: the version the form was opened with. */
  version?: number
}

export interface RecurringTaskQuery {
  projectId?: number
  includeEnded?: boolean
  page: number
  size: number
}

// ---------------------------------------------------------------------------
// Time tracking — /api/tasks/{id}/time, /api/tasks/time, /api/tasks/timer, /api/reports/time
// ---------------------------------------------------------------------------

export interface TimeEntry {
  id: number
  /** Null if the task was deleted or the caller may no longer see it. */
  task: { id: number; title: string; project: ProjectSummary } | null
  person: PersonRef
  startedAt: string
  /** Null while the timer is running, like `seconds`. */
  endedAt: string | null
  seconds: number | null
  /** Entered or corrected by hand. */
  manual: boolean
  note: string | null
  canEdit: boolean
  canDelete: boolean
}

export interface TimeEntryInput {
  startedAt: string
  endedAt: string
  note: string | null
}

export interface TaskTime {
  estimatedMinutes: number | null
  /** Finished time of everybody. */
  trackedSeconds: number
  /** Newest first: everybody's for the project's managers, otherwise the caller's own. */
  entries: TimeEntry[]
  canTrack: boolean
}

/** The caller's own entries that start in the period, newest first. */
export interface MyTime {
  from: string
  to: string
  trackedSeconds: number
  entries: TimeEntry[]
}

/** Time recorded in the projects the caller manages. */
export interface TimeReport {
  generatedAt: string
  timeZone: string
  from: string
  to: string
  trackedSeconds: number
  projects: { id: number; name: string; trackedSeconds: number; people: number }[]
  people: { userId: number; fullName: string; trackedSeconds: number; tasks: number }[]
  /** The tasks with the most time in the period, at most 50. */
  tasks: TimeReportTask[]
}

export interface TimeReportTask {
  id: number
  title: string
  projectId: number
  projectName: string
  trackedSeconds: number
  estimatedMinutes: number | null
  /** All time ever, which is what the estimate is compared with. */
  totalSeconds: number
}

/** Task counts of one project (`GET /api/tasks/progress`). */
export interface ProjectProgress {
  projectId: number
  total: number
  done: number
  overdue: number
  byStatus: Record<TaskStatus, number>
}

// ---------------------------------------------------------------------------
// Dashboard — GET /api/dashboard/summary
// ---------------------------------------------------------------------------

export const WORKLOAD_STATUSES = ['LIGHT', 'BALANCED', 'HIGH', 'OVERLOADED'] as const
export type WorkloadStatus = (typeof WORKLOAD_STATUSES)[number]

export interface DashboardKpis {
  activeProjects: number
  /** 0–1. Null when it cannot be calculated yet; the UI shows "Unavailable". */
  utilizationRate: number | null
  /** Average days from task creation to DONE. Null when there is no completed task. */
  averageCompletionDays: number | null
  atRiskProjects: number
}

export interface StatusCount {
  status: TaskStatus
  count: number
}

export interface PriorityCount {
  priority: TaskPriority
  count: number
}

export interface ActivityCell {
  /** ISO local date, e.g. 2026-12-17. */
  date: string
  /** Hour of day (0–23) the bucket starts at, in the user's timezone. */
  hour: number
  /** Number of task events (created, status changed, commented) in the bucket. */
  count: number
}

export interface TeamActivity {
  from: string
  to: string
  totalEvents: number
  /** Change vs the previous period of equal length, as a ratio (0.08 = +8%). Null if no prior data. */
  changeVsPreviousPeriod: number | null
  cells: ActivityCell[]
}

export interface WorkloadRow {
  userId: number
  fullName: string
  jobTitle: string | null
  /** False for a deactivated account that still holds open tasks. */
  active: boolean
  activeTasks: number
  overdueTasks: number
  status: WorkloadStatus
}

export interface DashboardSummary {
  generatedAt: string
  /** The IANA time zone used for "today" and the activity buckets. */
  timeZone: string
  kpis: DashboardKpis
  overdueTasks: number
  statusDistribution: StatusCount[]
  priorityDistribution: PriorityCount[]
  teamActivity: TeamActivity
  teamWorkload: WorkloadRow[]
}

// ---------------------------------------------------------------------------
// Dashboard — GET /api/dashboard/insights
// ---------------------------------------------------------------------------

/** An unfinished task with a due date. */
export interface DueTask {
  id: number
  title: string
  projectId: number
  projectName: string
  assigneeUserId: number | null
  assigneeName: string | null
  status: TaskStatus
  priority: TaskPriority
  dueAt: string
  overdue: boolean
}

/** How many there are, how many of them are overdue, and the first few by due date. */
export interface DueTasks {
  total: number
  overdue: number
  tasks: DueTask[]
}

/** At risk because of `overdueTasks`, `endDatePassed` or both. */
export interface ProjectRisk {
  id: number
  name: string
  endDate: string | null
  endDatePassed: boolean
  overdueTasks: number
  blockedTasks: number
  openTasks: number
  /** Share of done tasks, 0–1. */
  progress: number | null
}

/** Estimated against recorded time, for completed tasks that have both. */
export interface Effort {
  tasks: number
  estimatedMinutes: number
  trackedSeconds: number
  /** Completed tasks without an estimate or without recorded time. */
  tasksLeftOut: number
}

export interface ProjectEffort {
  id: number
  name: string
  tasks: number
  estimatedMinutes: number
  trackedSeconds: number
}

export interface DashboardInsights {
  generatedAt: string
  timeZone: string
  /** The caller's own tasks due by the end of today, overdue ones included. */
  myTasks: DueTasks
  /** Due from now until the end of the sixth day after today. */
  upcoming: DueTasks
  overdue: DueTasks
  /** The last 8 weeks from Monday and the last 6 months, the running ones included. */
  weeks: TrendPoint[]
  months: TrendPoint[]
  workload: { status: WorkloadStatus; people: number }[]
  /** `projects` are the first few. */
  risks: { total: number; projects: ProjectRisk[] }
  /** For the tasks completed in the last 30 days; `projects` are the first few. */
  effort: { total: Effort; projects: ProjectEffort[] }
}

// ---------------------------------------------------------------------------
// Notifications — /api/notifications (always the caller's own)
// ---------------------------------------------------------------------------

export const NOTIFICATION_TYPES = [
  'TASK_ASSIGNED',
  'TASK_UNASSIGNED',
  'TASK_STATUS_CHANGED',
  'TASK_PRIORITY_CHANGED',
  'TASK_UPDATED',
  'TASK_COMMENTED',
  'TASK_MENTIONED',
  'TASK_DUE_SOON',
  'TASK_OVERDUE',
  'PROJECT_MEMBER_ADDED',
  'PROJECT_MEMBER_REMOVED',
  'PROJECT_ROLE_CHANGED',
] as const
export type NotificationType = (typeof NOTIFICATION_TYPES)[number]

export interface AppNotification {
  id: number
  type: NotificationType
  title: string
  message: string
  /** What `referenceId` is the ID of; null if there is nothing to open. */
  referenceType: 'TASK' | 'PROJECT' | null
  referenceId: number | null
  read: boolean
  createdAt: string
}

export interface NotificationPreference {
  type: NotificationType
  enabled: boolean
  /** False for types that are always delivered (assignments and project membership). */
  optional: boolean
  /** Whether it also comes by email; null if there is no email for this type, or if the server sends none. */
  email: boolean | null
}

export interface NotificationPreferenceChange {
  type: NotificationType
  enabled: boolean
  /** Left out: stays as it is. */
  email?: boolean
}

// ---------------------------------------------------------------------------
// Audit log and system status — GET /api/audit, GET /api/system/status (ADMIN)
// ---------------------------------------------------------------------------

export type AuditAction =
  | 'SIGNED_IN'
  | 'SIGN_IN_FAILED'
  | 'SIGNED_OUT'
  | 'SESSION_REUSED'
  | 'SESSION_ENDED'
  | 'PASSWORD_CHANGED'
  | 'PASSWORD_RESET_REQUESTED'
  | 'PASSWORD_RESET_BY_EMAIL'
  | 'TWO_FACTOR_ENABLED'
  | 'TWO_FACTOR_DISABLED'
  | 'USER_CREATED'
  | 'USER_UPDATED'
  | 'USER_ROLE_CHANGED'
  | 'USER_ACTIVATED'
  | 'USER_DEACTIVATED'
  | 'USER_PASSWORD_RESET'
  | 'PROJECT_CREATED'
  | 'PROJECT_UPDATED'
  | 'PROJECT_ARCHIVED'
  | 'PROJECT_RESTORED'
  | 'MEMBER_ADDED'
  | 'MEMBER_ROLE_CHANGED'
  | 'MEMBER_REMOVED'
  | 'TASK_CREATED'
  | 'TASK_UPDATED'
  | 'TASK_STATUS_CHANGED'
  | 'TASK_PRIORITY_CHANGED'
  | 'TASK_ASSIGNEE_CHANGED'
  | 'TASK_DUE_DATE_CHANGED'
  | 'TASK_ESTIMATE_CHANGED'
  | 'TASK_DEPENDENCY_ADDED'
  | 'TASK_DEPENDENCY_REMOVED'
  | 'TASK_DEPENDENCY_OVERRIDDEN'
  | 'TASK_COMMENT_DELETED'
  | 'TASK_DELETED'
  | 'FILE_ADDED'
  | 'FILE_REPLACED'
  | 'FILE_DELETED'

export type AuditSubjectType = 'USER' | 'PROJECT' | 'TASK'

export interface AuditPerson {
  id: number
  /** Null if the account cannot be looked up. */
  name: string | null
}

export interface AuditEntry {
  id: number
  occurredAt: string
  action: AuditAction
  /** Null if unknown (a failed sign-in) or if the system did it. */
  actor: AuditPerson | null
  subjectType: AuditSubjectType
  /** Null for a failed sign-in with an address that belongs to no account. */
  subjectId: number | null
  /** The name at that time. */
  subjectName: string | null
  projectId: number | null
  /** For changes of project members: whose membership. */
  affectedUser: AuditPerson | null
  oldValue: string | null
  newValue: string | null
  requestId: string | null
}

export interface AuditFilter {
  /** Instants; `to` itself is not included. */
  from?: string
  to?: string
  projectId?: number
  userId?: number
  actions?: AuditAction[]
  subjectType?: AuditSubjectType
}

export interface AuditQuery extends AuditFilter {
  page: number
  size: number
}

export interface ServiceCheck {
  up: boolean
  /** How long the answer took; null without one. */
  millis: number | null
}

export interface JobStatus {
  name: string
  lastRunAt: string
  lastMillis: number
  lastHandled: number
  /** Null if the last run was successful. */
  failingSince: string | null
}

/** If `available` is false, the service did not answer and everything else is null. */
export interface ServiceStatus {
  service: string
  available: boolean
  startedAt: string | null
  database: ServiceCheck | null
  redis: ServiceCheck | null
  memory: { usedMb: number; maxMb: number } | null
  /** Null if the service sends no events or its database does not answer. */
  outgoingEvents: { waiting: number; oldestSince: string | null; failed: number } | null
  jobs: JobStatus[] | null
}

export interface SystemStatus {
  checkedAt: string
  services: ServiceStatus[]
  email: {
    configured: boolean
    waiting: number
    sentToday: number
    failedToday: number
    /** Codes, links and warnings about accounts. */
    accountSentToday: number
    accountFailedToday: number
  }
  liveConnections: number
}

// ---------------------------------------------------------------------------
// Team members — GET /api/team (people in the projects the caller can see)
// ---------------------------------------------------------------------------

export const TEAM_SORTS = ['name', 'openTasks', 'overdueTasks', 'completedTasks', 'estimatedMinutes', 'workload'] as const
export type TeamSortField = (typeof TEAM_SORTS)[number]

export interface TeamQuery {
  q?: string
  projectId?: number
  page: number
  size: number
  sort?: `${TeamSortField},${'asc' | 'desc'}`
}

export interface MemberProject {
  id: number
  name: string
  projectRole: ProjectRole
}

export interface TeamMember {
  userId: number
  fullName: string
  email: string
  jobTitle: string | null
  role: Role
  active: boolean
  /** Only projects the caller can see. */
  projects: MemberProject[]
  /** Counted in the caller's visible projects (or the chosen one). */
  openTasks: number
  overdueTasks: number
  /** Finished in the last 30 days. */
  completedTasks: number
  /** The estimates of the open tasks added up… */
  estimatedMinutes: number
  /** …and how many of them have no estimate. */
  tasksWithoutEstimate: number
  workload: WorkloadStatus
}

// ---------------------------------------------------------------------------
// Analytics and reports — GET /api/analytics, /api/reports/** (ADMIN, PROJECT_MANAGER)
// Dates are calendar dates (`YYYY-MM-DD`) in the `tz` sent with the request.
// ---------------------------------------------------------------------------

export interface PeriodQuery {
  from: string
  to: string
  tz: string
  projectId?: number
}

export interface PeriodTotals {
  /** Created / completed within the period. */
  created: number
  completed: number
  /** Right now. */
  open: number
  overdue: number
}

/** One day, or a week starting at `start` (the last may be shorter). `end` is inclusive. */
export interface TrendPoint {
  start: string
  end: string
  created: number
  completed: number
}

export interface ProjectReportRow {
  id: number
  name: string
  status: ProjectStatus
  startDate: string | null
  endDate: string | null
  /** Right now. */
  total: number
  done: number
  open: number
  overdue: number
  /** done ÷ total (0–1); null for a project without tasks. */
  progress: number | null
  createdInPeriod: number
  completedInPeriod: number
}

export interface AnalyticsSummary {
  generatedAt: string
  timeZone: string
  from: string
  to: string
  granularity: 'DAY' | 'WEEK'
  totals: PeriodTotals
  trend: TrendPoint[]
  statusDistribution: StatusCount[]
  priorityDistribution: PriorityCount[]
  projects: ProjectReportRow[]
  workload: WorkloadRow[]
  performance: Performance
}

/** How the work of the period went. */
export interface Performance {
  /** In the period of the same length just before. */
  createdBefore: number
  completedBefore: number
  /** From creation to completion; null if nothing was completed in the period. */
  averageCompletionDays: number | null
  /** Completed by the due date or after it; tasks without a due date are neither. */
  onTime: number
  late: number
  onTimeRate: number | null
  effort: Effort
}

export interface ProjectReport {
  generatedAt: string
  timeZone: string
  from: string
  to: string
  totals: PeriodTotals
  projects: ProjectReportRow[]
}

/** What people completed in the projects the caller manages, most completed tasks first. */
export interface ProductivityReport {
  generatedAt: string
  timeZone: string
  from: string
  to: string
  totals: {
    completed: number
    /** Completed tasks without an assignee: counted here, but for nobody in the list. */
    completedUnassigned: number
    onTime: number
    late: number
    onTimeRate: number | null
    averageCompletionDays: number | null
    trackedSeconds: number
  }
  people: PersonProductivity[]
}

export interface PersonProductivity {
  userId: number
  fullName: string
  jobTitle: string | null
  active: boolean
  completed: number
  onTime: number
  late: number
  onTimeRate: number | null
  averageCompletionDays: number | null
  /** Right now, like `overdueTasks`. */
  openTasks: number
  overdueTasks: number
  trackedSeconds: number
}

export type ReportDownload = 'projects' | 'tasks' | 'productivity' | 'workload' | 'time' | 'overdue'
/** CSV exists for `projects` and `tasks` only. */
export type ReportFormat = 'xlsx' | 'pdf' | 'csv'
