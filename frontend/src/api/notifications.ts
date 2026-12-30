import { apiClient } from './client'
import type { AppNotification, NotificationPreference, NotificationType, Page } from './types'

export interface NotificationQuery {
  unread?: boolean
  page?: number
  size?: number
}

export async function listNotifications(query: NotificationQuery = {}): Promise<Page<AppNotification>> {
  const { data } = await apiClient.get<Page<AppNotification>>('/notifications', {
    params: { unread: query.unread || undefined, page: query.page, size: query.size },
  })
  return data
}

export async function getUnreadNotificationCount(): Promise<number> {
  const { data } = await apiClient.get<{ count: number }>('/notifications/unread-count')
  return data.count
}

export async function markNotificationRead(id: number): Promise<AppNotification> {
  const { data } = await apiClient.patch<AppNotification>(`/notifications/${id}/read`)
  return data
}

export async function markNotificationUnread(id: number): Promise<AppNotification> {
  const { data } = await apiClient.patch<AppNotification>(`/notifications/${id}/unread`)
  return data
}

export async function markAllNotificationsRead(): Promise<number> {
  const { data } = await apiClient.post<{ updated: number }>('/notifications/read-all')
  return data.updated
}

export async function getNotificationPreferences(): Promise<NotificationPreference[]> {
  const { data } = await apiClient.get<NotificationPreference[]>('/notifications/preferences')
  return data
}

/** Only the listed types change. Returns every type with its new setting. */
export async function updateNotificationPreferences(
  changes: { type: NotificationType; enabled: boolean }[],
): Promise<NotificationPreference[]> {
  const { data } = await apiClient.put<NotificationPreference[]>('/notifications/preferences', { preferences: changes })
  return data
}
