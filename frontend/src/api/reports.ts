import { apiClient } from './client'
import type { PeriodQuery, ProductivityReport, ProjectReport, ReportDownload, ReportFormat } from './types'

/** A long report takes a while to write and to send. */
const DOWNLOAD_TIMEOUT_MS = 120_000

/** Project summary for a period. ADMIN and PROJECT_MANAGER only (the server answers 403 otherwise). */
export async function fetchProjectReport(query: PeriodQuery): Promise<ProjectReport> {
  const { data } = await apiClient.get<ProjectReport>('/reports/projects', { params: query })
  return data
}

/** What people completed in the projects the caller manages. */
export async function fetchProductivityReport(query: PeriodQuery): Promise<ProductivityReport> {
  const { data } = await apiClient.get<ProductivityReport>('/reports/productivity', { params: query })
  return data
}

export interface DownloadedFile {
  filename: string
  blob: Blob
}

export function downloadReport(kind: ReportDownload, format: ReportFormat, query: PeriodQuery): Promise<DownloadedFile> {
  return downloadFile(`/reports/${kind}.${format}`, query, `taskflow-${kind}_${query.from}_${query.to}.${format}`)
}

/**
 * Fetches an export with the signed-in user's token (a plain link could not send it).
 * The file name comes from the server's Content-Disposition header.
 */
export async function downloadFile(url: string, params: object, defaultName: string): Promise<DownloadedFile> {
  const response = await apiClient.get<Blob>(url, { params, responseType: 'blob', timeout: DOWNLOAD_TIMEOUT_MS })
  const disposition = response.headers['content-disposition']
  return {
    filename: filenameFrom(typeof disposition === 'string' ? disposition : undefined) ?? defaultName,
    blob: response.data,
  }
}

/** `attachment; filename="a.csv"` → `a.csv`. Only plain, safe names are accepted. */
export function filenameFrom(disposition: string | undefined): string | null {
  // The whole value must be a plain name: no path separators, not starting with a dot.
  const match = disposition?.match(/filename="?([\w-][\w.-]*)"?\s*(?:;|$)/i)
  return match ? match[1] : null
}
