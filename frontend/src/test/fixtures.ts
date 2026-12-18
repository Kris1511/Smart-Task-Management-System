import type { Project, ProjectReportRow, Task, TeamMember } from '../api/types'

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
    ...overrides,
  }
}

/** A task as the API returns it, for component tests. */
export function testTask(id: number, overrides: Partial<Task> = {}): Task {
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
    completedAt: null,
    createdAt: '2026-12-01T09:00:00Z',
    updatedAt: '2026-12-01T09:00:00Z',
    projectArchived: false,
    canEdit: true,
    canChangeStatus: true,
    canComment: true,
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
