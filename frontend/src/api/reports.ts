import { apiClient } from './client'
import type { PeriodQuery, ProjectReport, ReportDownload } from './types'

/** Project summary for a period. ADMIN and PROJECT_MANAGER only (the server answers 403 otherwise). */
export async function fetchProjectReport(query: PeriodQuery): Promise<ProjectReport> {
  const { data } = await apiClient.get<ProjectReport>('/reports/projects', { params: query })
  return data
}

export interface DownloadedFile {
  filename: string
  blob: Blob
}

/**
 * Fetches a CSV export with the signed-in user's token (a plain link could not send it).
 * The file name comes from the server's Content-Disposition header.
 */
export async function downloadReport(kind: ReportDownload, query: PeriodQuery): Promise<DownloadedFile> {
  const response = await apiClient.get<Blob>(`/reports/${kind}.csv`, { params: query, responseType: 'blob' })
  const disposition = response.headers['content-disposition']
  return {
    filename: filenameFrom(typeof disposition === 'string' ? disposition : undefined) ?? `taskflow-${kind}_${query.from}_${query.to}.csv`,
    blob: response.data,
  }
}

/** `attachment; filename="a.csv"` → `a.csv`. Only plain, safe names are accepted. */
export function filenameFrom(disposition: string | undefined): string | null {
  // The whole value must be a plain name: no path separators, not starting with a dot.
  const match = disposition?.match(/filename="?([\w-][\w.-]*)"?\s*(?:;|$)/i)
  return match ? match[1] : null
}
