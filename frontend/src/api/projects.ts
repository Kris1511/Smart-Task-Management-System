import { apiClient } from './client'
import type { Page, Project, ProjectInput, ProjectMember, ProjectQuery, ProjectRole, UpdateProjectInput } from './types'

/** Lists only projects the caller may see (all of them for admins). */
export async function listProjects(query: ProjectQuery): Promise<Page<Project>> {
  const { data } = await apiClient.get<Page<Project>>('/projects', { params: query })
  return data
}

export async function getProject(id: number): Promise<Project> {
  const { data } = await apiClient.get<Project>(`/projects/${id}`)
  return data
}

export async function createProject(input: ProjectInput): Promise<Project> {
  const { data } = await apiClient.post<Project>('/projects', input)
  return data
}

export async function updateProject(id: number, input: UpdateProjectInput): Promise<Project> {
  const { data } = await apiClient.put<Project>(`/projects/${id}`, input)
  return data
}

export async function archiveProject(id: number): Promise<void> {
  await apiClient.delete(`/projects/${id}`)
}

export async function restoreProject(id: number): Promise<Project> {
  const { data } = await apiClient.post<Project>(`/projects/${id}/restore`)
  return data
}

export async function listProjectMembers(projectId: number): Promise<ProjectMember[]> {
  const { data } = await apiClient.get<ProjectMember[]>(`/projects/${projectId}/members`)
  return data
}

export async function addProjectMember(projectId: number, userId: number, projectRole: ProjectRole): Promise<ProjectMember> {
  const { data } = await apiClient.post<ProjectMember>(`/projects/${projectId}/members`, { userId, projectRole })
  return data
}

export async function changeProjectMemberRole(projectId: number, userId: number, projectRole: ProjectRole): Promise<ProjectMember> {
  const { data } = await apiClient.patch<ProjectMember>(`/projects/${projectId}/members/${userId}`, { projectRole })
  return data
}

export async function removeProjectMember(projectId: number, userId: number): Promise<void> {
  await apiClient.delete(`/projects/${projectId}/members/${userId}`)
}
