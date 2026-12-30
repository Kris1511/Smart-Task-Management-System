import {
  TASK_STATUSES,
  type Attachment,
  type Project,
  type ProjectMember,
  type ProjectReportRow,
  type RecurringTask,
  type Task,
  type TaskComment,
  type TeamMember,
  type TimeEntry,
} from '../api/types'

/** A project as the API returns it, for component tests. */
export function testProject(id: number, overrides: Partial<Project> = {}): Project {
  return {
    id,
    name: `Project ${id}`,
    description: null,
    status: 'ACTIVE',
    startDate: null,
    endDate: null,
    owner: { id: 2, fullName: 'Test Manager' },
    memberCount: 1,
    myRole: 'OWNER',
    canManage: true,
    archived: false,
    archivedAt: null,
    createdAt: '2026-12-01T09:00:00Z',
    updatedAt: '2026-12-01T09:00:00Z',
    version: 0,
    ...overrides,
  }
}

/** A task as the API returns it, for component tests. */
export function testTask(id: number, overrides: Partial<Task> = {}): Task {
  const { status = 'TODO', canChangeStatus = true } = overrides
  // The server's rule: a blocked task is not done, and a done one is not blocked, without a step in between.
  const refused = { DONE: 'BLOCKED', BLOCKED: 'DONE' }[status as string]
  return {
    id,
    project: { id: 1, name: 'Website relaunch' },
    title: `Task ${id}`,
    description: null,
    status: 'TODO',
    priority: 'MEDIUM',
    assignee: null,
    reporter: { id: 2, fullName: 'Test Manager' },
    dueAt: null,
    overdue: false,
    estimatedMinutes: null,
    openDependencies: 0,
    recurringTaskId: null,
    completedAt: null,
    createdAt: '2026-12-01T09:00:00Z',
    updatedAt: '2026-12-01T09:00:00Z',
    version: 0,
    projectArchived: false,
    canEdit: true,
    canChangeStatus: true,
    allowedStatuses: canChangeStatus ? TASK_STATUSES.filter((s) => s !== status && s !== refused) : [],
    canComment: true,
    ...overrides,
  }
}

/** Somebody else's comment, which the reader may not change. */
export function testComment(id: number, overrides: Partial<TaskComment> = {}): TaskComment {
  return {
    id,
    author: { id: 2, fullName: 'Test Manager' },
    body: `Comment ${id}`,
    createdAt: '2026-12-02T10:00:00Z',
    editedAt: null,
    mentions: [],
    canEdit: false,
    canDelete: false,
    ...overrides,
  }
}

/** A file on a task or project. */
export function testAttachment(id: number, overrides: Partial<Attachment> = {}): Attachment {
  return {
    id,
    fileName: `File ${id}.pdf`,
    type: 'PDF',
    size: 2048,
    uploadedBy: { id: 2, fullName: 'Test Manager' },
    uploadedAt: '2026-12-02T10:00:00Z',
    canChange: true,
    ...overrides,
  }
}

export function testProjectMember(userId: number, fullName: string, overrides: Partial<ProjectMember> = {}): ProjectMember {
  return {
    userId,
    fullName,
    email: `person${userId}@test.local`,
    jobTitle: null,
    role: 'EMPLOYEE',
    active: true,
    projectRole: 'MEMBER',
    joinedAt: '2026-12-01T09:00:00Z',
    ...overrides,
  }
}

/** A team member as GET /api/team returns it. */
export function testMember(userId: number, overrides: Partial<TeamMember> = {}): TeamMember {
  return {
    userId,
    fullName: `Person ${userId}`,
    email: `person${userId}@test.local`,
    jobTitle: null,
    role: 'EMPLOYEE',
    active: true,
    projects: [{ id: 1, name: 'Project 1', projectRole: 'MEMBER' }],
    openTasks: 0,
    overdueTasks: 0,
    completedTasks: 0,
    estimatedMinutes: 0,
    tasksWithoutEstimate: 0,
    workload: 'LIGHT',
    ...overrides,
  }
}

/** A project row of analytics and reports. */
export function testProjectRow(id: number, overrides: Partial<ProjectReportRow> = {}): ProjectReportRow {
  return {
    id,
    name: `Project ${id}`,
    status: 'ACTIVE',
    startDate: null,
    endDate: null,
    total: 4,
    done: 1,
    open: 3,
    overdue: 1,
    progress: 0.25,
    createdInPeriod: 2,
    completedInPeriod: 1,
    ...overrides,
  }
}

/** A finished time entry of the signed-in employee. */
export function testTimeEntry(id: number, overrides: Partial<TimeEntry> = {}): TimeEntry {
  return {
    id,
    task: { id: 7, title: 'Build login page', project: { id: 1, name: 'Website relaunch' } },
    person: { id: 3, fullName: 'Test Employee' },
    startedAt: '2026-12-16T04:00:00Z',
    endedAt: '2026-12-16T05:30:00Z',
    seconds: 5400,
    manual: false,
    note: null,
    canEdit: true,
    canDelete: true,
    ...overrides,
  }
}

/** A weekly rule, every Monday. */
export function testRecurringTask(id: number, overrides: Partial<RecurringTask> = {}): RecurringTask {
  return {
    id,
    project: { id: 1, name: 'Website relaunch' },
    title: `Recurring ${id}`,
    description: null,
    assignee: null,
    priority: 'MEDIUM',
    estimatedMinutes: null,
    frequency: 'WEEKLY',
    interval: 1,
    startDate: '2027-01-04',
    endDate: null,
    timeZone: 'Asia/Kolkata',
    createDaysBefore: 0,
    status: 'ACTIVE',
    nextDate: '2027-01-04',
    nextRunAt: '2027-01-03T18:30:00Z',
    createdBy: { id: 2, fullName: 'Test Manager' },
    version: 0,
    canEdit: true,
    ...overrides,
  }
}
