import type { AttachmentType } from '../../api/types'

const ENDINGS = ['pdf', 'doc', 'docx', 'xls', 'xlsx', 'png', 'jpg', 'jpeg']

/** For the browser's file dialog. */
export const ACCEPTED = ENDINGS.map((ending) => `.${ending}`).join(',')
export const ALLOWED_TEXT = 'PDF, Word, Excel, PNG and JPG files up to 10 MB'
const MAX_BYTES = 10 * 1024 * 1024

export const FILE_TYPE_LABELS: Record<AttachmentType, string> = {
  PDF: 'PDF',
  DOC: 'Word',
  DOCX: 'Word',
  XLS: 'Excel',
  XLSX: 'Excel',
  PNG: 'Image',
  JPG: 'Image',
}

/** Why a file cannot be uploaded, before it is sent. The server checks again, and looks into the file as well. */
export function fileProblem(file: File): string | null {
  const ending = file.name.includes('.') ? file.name.slice(file.name.lastIndexOf('.') + 1).toLowerCase() : ''
  if (!ENDINGS.includes(ending)) return `“${file.name}” cannot be added. Allowed are ${ALLOWED_TEXT}.`
  if (file.size === 0) return `“${file.name}” is empty.`
  if (file.size > MAX_BYTES) return `“${file.name}” is too large (${formatBytes(file.size)}). The limit is 10 MB.`
  return null
}

/** "812 KB", "3.4 MB" */
export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} bytes`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}
