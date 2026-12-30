import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { searchDirectory } from '../../api/directory'
import {
  addProjectMember,
  archiveProject,
  changeProjectMemberRole,
  createProject,
  getProject,
  listProjectMembers,
  listProjects,
  removeProjectMember,
  restoreProject,
  updateProject,
} from '../../api/projects'
import type { ProjectInput, ProjectQuery, ProjectRole, UpdateProjectInput } from '../../api/types'
import { dashboardKey } from '../dashboard/queries'
import { tasksKey } from '../tasks/queries'

/** Every project query lives under this key, so one invalidation refreshes lists, details and members. */
export const projectsKey = ['projects'] as const

export function useProjects(query: ProjectQuery) {
  return useQuery({
    queryKey: [...projectsKey, 'list', query],
    queryFn: () => listProjects(query),
    placeholderData: keepPreviousData,
  })
}

/** Disabled for an invalid ID (e.g. /projects/abc), so no request is sent. */
export function useProject(id: number) {
  return useQuery({
    queryKey: [...projectsKey, 'detail', id],
    queryFn: () => getProject(id),
    enabled: Number.isInteger(id) && id > 0,
  })
}

export function useProjectMembers(id: number, enabled = true) {
  return useQuery({
    queryKey: [...projectsKey, 'members', id],
    queryFn: () => listProjectMembers(id),
    enabled: enabled && Number.isInteger(id) && id > 0,
  })
}

function useProjectMutation<TArgs, TResult>(fn: (args: TArgs) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    // Project changes affect tasks too: archiving makes them read-only, removing a member unassigns them.
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: projectsKey }),
        queryClient.invalidateQueries({ queryKey: tasksKey }),
        queryClient.invalidateQueries({ queryKey: dashboardKey }),
      ]),
  })
}

export const useCreateProject = () => useProjectMutation((input: ProjectInput) => createProject(input))
export const useUpdateProject = () =>
  useProjectMutation(({ id, input }: { id: number; input: UpdateProjectInput }) => updateProject(id, input))
export const useArchiveProject = () => useProjectMutation((id: number) => archiveProject(id))
export const useRestoreProject = () => useProjectMutation((id: number) => restoreProject(id))
export const useAddMember = () =>
  useProjectMutation(({ projectId, userId, role }: { projectId: number; userId: number; role: ProjectRole }) =>
    addProjectMember(projectId, userId, role),
  )
export const useChangeMemberRole = () =>
  useProjectMutation(({ projectId, userId, role }: { projectId: number; userId: number; role: ProjectRole }) =>
    changeProjectMemberRole(projectId, userId, role),
  )
export const useRemoveMember = () =>
  useProjectMutation(({ projectId, userId }: { projectId: number; userId: number }) => removeProjectMember(projectId, userId))

/** People picker. Disabled until the dialog is open. */
export function useDirectorySearch(q: string, enabled: boolean) {
  return useQuery({
    queryKey: ['directory', q],
    queryFn: () => searchDirectory(q),
    enabled,
    placeholderData: keepPreviousData,
  })
}
