import { apiClient } from './client'
import { downloadFile, type DownloadedFile } from './reports'
import type { AuditEntry, AuditFilter, AuditQuery, Page, SystemStatus } from './types'

/** ADMIN-only endpoints; the backend answers 403 for anyone else. */
export async function listAudit(query: AuditQuery): Promise<Page<AuditEntry>> {
  const { data } = await apiClient.get<Page<AuditEntry>>('/audit', { params: auditParams(query) })
  return data
}

/** Everything the filter finds, not only one page. Times in the file are in `timeZone`. */
export function downloadAudit(format: 'xlsx' | 'pdf', filter: AuditFilter, timeZone: string): Promise<DownloadedFile> {
  return downloadFile(`/audit/export.${format}`, { ...auditParams(filter), tz: timeZone }, `taskflow-audit.${format}`)
}

function auditParams({ actions, ...query }: AuditFilter) {
  return { ...query, action: actions?.length ? actions.join(',') : undefined }
}

export async function getSystemStatus(): Promise<SystemStatus> {
  const { data } = await apiClient.get<SystemStatus>('/system/status')
  return data
}
