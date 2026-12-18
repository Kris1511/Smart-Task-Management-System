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
  activeTasks: number
  overdueTasks: number
  status: WorkloadStatus
}

export interface DashboardSummary {
  generatedAt: string
  kpis: DashboardKpis
  overdueTasks: number
  statusDistribution: StatusCount[]
  priorityDistribution: PriorityCount[]
  teamActivity: TeamActivity
  teamWorkload: WorkloadRow[]
}
