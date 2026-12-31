import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  getNotificationPreferences,
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  markNotificationUnread,
  updateNotificationPreferences,
  type NotificationQuery,
} from '../../api/notifications'
import type { NotificationPreference } from '../../api/types'
import { useLiveConnected } from './liveStatus'

/** Every notification query (lists and the unread count) lives under this key. */
export const notificationsKey = ['notifications'] as const

export const unreadCountKey = [...notificationsKey, 'unread-count'] as const

/** How often the header badge asks for new notifications while the tab is visible and nothing arrives by itself. */
export const UNREAD_POLL_MS = 60_000
/** With a live connection this is only a safety net. */
const UNREAD_POLL_WHEN_LIVE_MS = 10 * 60_000

export function useNotifications(query: NotificationQuery) {
  return useQuery({
    queryKey: [...notificationsKey, 'list', query],
    queryFn: () => listNotifications(query),
    placeholderData: keepPreviousData,
  })
}

export function useUnreadNotificationCount() {
  const live = useLiveConnected()
  return useQuery({
    queryKey: unreadCountKey,
    queryFn: getUnreadNotificationCount,
    refetchInterval: live ? UNREAD_POLL_WHEN_LIVE_MS : UNREAD_POLL_MS,
    refetchIntervalInBackground: false,
  })
}

function useNotificationMutation<TArgs, TResult>(fn: (args: TArgs) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: notificationsKey }),
  })
}

export const useMarkNotificationRead = () => useNotificationMutation((id: number) => markNotificationRead(id))
export const useMarkNotificationUnread = () => useNotificationMutation((id: number) => markNotificationUnread(id))
export const useMarkAllNotificationsRead = () => useNotificationMutation(() => markAllNotificationsRead())

const preferencesKey = [...notificationsKey, 'preferences'] as const

export function useNotificationPreferences() {
  return useQuery({ queryKey: preferencesKey, queryFn: getNotificationPreferences })
}

const preferencesMutationKey = [...preferencesKey, 'update'] as const

/**
 * Optimistic: a checkbox flips at once and flips back if the save fails. After the last pending save the
 * list is refetched, so overlapping saves cannot leave an older answer on screen.
 */
export function useUpdateNotificationPreferences() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey: preferencesMutationKey,
    mutationFn: (changes: Parameters<typeof updateNotificationPreferences>[0]) => updateNotificationPreferences(changes),
    onMutate: async (changes) => {
      await queryClient.cancelQueries({ queryKey: preferencesKey })
      const previous = queryClient.getQueryData<NotificationPreference[]>(preferencesKey)
      queryClient.setQueryData<NotificationPreference[]>(preferencesKey, (list) =>
        list?.map((p) => {
          const change = changes.find((c) => c.type === p.type)
          return change ? { ...p, enabled: change.enabled, email: change.email ?? p.email } : p
        }),
      )
      return { previous }
    },
    onError: (_error, _changes, result) => {
      if (result?.previous) queryClient.setQueryData(preferencesKey, result.previous)
    },
    onSettled: () =>
      queryClient.isMutating({ mutationKey: preferencesMutationKey }) === 1
        ? queryClient.invalidateQueries({ queryKey: preferencesKey })
        : undefined,
  })
}
