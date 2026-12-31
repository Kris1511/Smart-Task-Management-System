import { Download } from 'lucide-react'
import type { DownloadedFile } from '../../api/reports'
import type { ReportFormat } from '../../api/types'
import type { Downloads } from '../../hooks/useDownload'
import { Button } from './Button'

const FORMAT_LABELS: Record<ReportFormat, string> = { xlsx: 'Excel', pdf: 'PDF', csv: 'CSV' }

/** One button per file format of the same report. */
export function DownloadButtons<F extends ReportFormat>({
  name,
  formats,
  downloads,
  fetchFile,
}: {
  /** What is downloaded, e.g. "Task list". */
  name: string
  formats: readonly F[]
  downloads: Downloads
  fetchFile: (format: F) => Promise<DownloadedFile>
}) {
  return (
    <div className="flex flex-wrap gap-2">
      {formats.map((format) => {
        const key = `${name} ${format}`
        return (
          <Button
            key={format}
            variant="secondary"
            size="sm"
            icon={<Download className="h-3.5 w-3.5" aria-hidden="true" />}
            aria-label={`Download ${name.toLowerCase()} (${FORMAT_LABELS[format]})`}
            loading={downloads.pending === key}
            disabled={downloads.pending !== null}
            onClick={() => void downloads.start(key, () => fetchFile(format))}
          >
            {FORMAT_LABELS[format]}
          </Button>
        )
      })}
    </div>
  )
}

export function DownloadError({ message }: { message: string | null }) {
  if (!message) return null
  return (
    <div role="alert" className="mb-3 rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
      {message}
    </div>
  )
}
