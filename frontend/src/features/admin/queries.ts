import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { UpdateUserRequest, UserQuery } from '../../api/types'
import { createUser, listUsers, resetUserPassword, updateUser } from '../../api/users'

export const usersQueryKey = ['admin', 'users'] as const

export function useUsers(query: UserQuery) {
  return useQuery({
    queryKey: [...usersQueryKey, query],
    queryFn: () => listUsers(query),
    // Keep the current page on screen while the next one loads.
    placeholderData: keepPreviousData,
  })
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

export function useResetPassword() {
  return useMutation({
    mutationFn: ({ id, password }: { id: number; password: string }) => resetUserPassword(id, password),
  })
}
