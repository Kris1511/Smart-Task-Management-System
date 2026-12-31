import { useState } from 'react'
import { ApiError } from '../api/client'
import type { DownloadedFile } from '../api/reports'
import { saveFile } from '../utils/saveFile'

export interface Downloads {
  /** The key of the download that is running, or null. */
  pending: string | null
  /** Why the last one failed. */
  error: string | null
  start: (key: string, fetchFile: () => Promise<DownloadedFile>) => Promise<void>
}

/** Fetches one file at a time and hands it to the browser. */
export function useDownload(): Downloads {
  const [pending, setPending] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const start = async (key: string, fetchFile: () => Promise<DownloadedFile>) => {
    setPending(key)
    setError(null)
    try {
      const file = await fetchFile()
      saveFile(file.blob, file.filename)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'The download failed. Please try again.')
    } finally {
      setPending(null)
    }
  }
  return { pending, error, start }
}
