import type { Project } from '../api/types'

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
