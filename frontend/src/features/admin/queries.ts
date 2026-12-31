import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getSystemStatus, listAudit } from '../../api/admin'
import type { AuditQuery, UpdateUserRequest, User, UserQuery } from '../../api/types'
import { createUser, disableUserTwoFactor, listUsers, resetUserPassword, updateUser } from '../../api/users'

export const usersQueryKey = ['admin', 'users'] as const
export const auditKey = ['admin', 'audit'] as const

export function useUsers(query: UserQuery) {
  return useQuery({
    queryKey: [...usersQueryKey, query],
    queryFn: () => listUsers(query),
    // Keep the current page on screen while the next one loads.
    placeholderData: keepPreviousData,
  })
}

/** Every account, by name, for choosing one. The API gives at most 100 at a time. */
export function useAllUsers() {
  return useQuery({
    queryKey: [...usersQueryKey, 'all'],
    queryFn: async () => {
      const all: User[] = []
      for (let page = 0, pages = 1; page < pages; page++) {
        const result = await listUsers({ page, size: 100, sort: 'fullName,asc' })
        all.push(...result.content)
        pages = result.totalPages
      }
      return all
    },
  })
}

export function useAudit(query: AuditQuery) {
  return useQuery({
    queryKey: [...auditKey, query],
    queryFn: () => listAudit(query),
    placeholderData: keepPreviousData,
  })
}

export function useSystemStatus() {
  return useQuery({ queryKey: ['admin', 'system'], queryFn: getSystemStatus, refetchInterval: 30_000 })
}

export function useCreateUser() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: createUser,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: usersQueryKey }),
  })
}

export function useUpdateUser() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ id, changes }: { id: number; changes: UpdateUserRequest }) => updateUser(id, changes),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: usersQueryKey }),
  })
}

export function useDisableTwoFactor() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => disableUserTwoFactor(id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: usersQueryKey }),
  })
}

export function useResetPassword() {
  return useMutation({
    mutationFn: ({ id, password }: { id: number; password: string }) => resetUserPassword(id, password),
  })
}
