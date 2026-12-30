import { apiClient } from './client'
import type { Attachment } from './types'

/** What the files belong to. */
export interface FileOwner {
  kind: 'tasks' | 'projects'
  id: number
}

/** Files take longer than other requests: 10 MB over a slow connection. */
const TRANSFER_TIMEOUT_MS = 5 * 60_000

const url = (owner: FileOwner) => `/${owner.kind}/${owner.id}/attachments`

export async function listAttachments(owner: FileOwner): Promise<Attachment[]> {
  const { data } = await apiClient.get<Attachment[]>(url(owner))
  return data
}

export interface UploadOptions {
  /** The file that the new one takes the place of. */
  replaces?: number
  /** 0–1. */
  onProgress?: (share: number) => void
}

export async function uploadAttachment(owner: FileOwner, file: File, { replaces, onProgress }: UploadOptions = {}): Promise<Attachment> {
  const form = new FormData()
  form.append('file', file)
  const { data } = await apiClient.request<Attachment>({
    method: replaces === undefined ? 'post' : 'put',
    url: replaces === undefined ? url(owner) : `${url(owner)}/${replaces}`,
    data: form,
    headers: { 'Content-Type': 'multipart/form-data' }, // the browser adds the boundary
    timeout: TRANSFER_TIMEOUT_MS,
    onUploadProgress: (event) => onProgress?.(event.progress ?? 0),
  })
  return data
}

export async function deleteAttachment(owner: FileOwner, attachmentId: number): Promise<void> {
  await apiClient.delete(`${url(owner)}/${attachmentId}`)
}

/** With the signed-in user's token, which a plain link could not send. */
export async function downloadAttachment(owner: FileOwner, attachmentId: number): Promise<Blob> {
  const { data } = await apiClient.get<Blob>(`${url(owner)}/${attachmentId}/content`, {
    responseType: 'blob',
    timeout: TRANSFER_TIMEOUT_MS,
  })
  return data
}
