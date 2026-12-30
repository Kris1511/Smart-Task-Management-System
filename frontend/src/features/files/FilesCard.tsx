import { Download, FileImage, FileSpreadsheet, FileText, Replace, Trash2, Upload } from 'lucide-react'
import { useRef, useState, type ChangeEvent } from 'react'
import { downloadAttachment, type FileOwner } from '../../api/attachments'
import { ApiError } from '../../api/client'
import type { Attachment, AttachmentType } from '../../api/types'
import { Button, IconButton } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ConfirmDialog } from '../../components/ui/Dialog'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { formatDateTime } from '../../utils/format'
import { saveFile } from '../../utils/saveFile'
import { ACCEPTED, ALLOWED_TEXT, FILE_TYPE_LABELS, fileProblem, formatBytes } from './fileRules'
import { useAttachments, useDeleteAttachment, useUploadAttachment } from './queries'

const TYPE_ICONS: Record<AttachmentType, typeof FileText> = {
  PDF: FileText,
  DOC: FileText,
  DOCX: FileText,
  XLS: FileSpreadsheet,
  XLSX: FileSpreadsheet,
  PNG: FileImage,
  JPG: FileImage,
}

const messageOf = (error: unknown) => (error instanceof ApiError ? error.message : 'That did not work. Please try again.')

/** Files of a task or project. Whoever sees it may add files; the server says which ones the reader may change. */
export function FilesCard({ owner, canAdd }: { owner: FileOwner; canAdd: boolean }) {
  const files = useAttachments(owner)
  const upload = useUploadAttachment(owner)
  const remove = useDeleteAttachment(owner)
  const input = useRef<HTMLInputElement>(null)
  /** The file that the next chosen one replaces; null to add one. */
  const replacing = useRef<Attachment | null>(null)
  const [sending, setSending] = useState<{ name: string; share: number } | null>(null)
  const [deleting, setDeleting] = useState<Attachment | null>(null)
  const [loadingId, setLoadingId] = useState<number | null>(null)
  const [errors, setErrors] = useState<string[]>([])

  const pick = (replaced: Attachment | null) => {
    replacing.current = replaced
    if (input.current) {
      input.current.multiple = replaced === null
      input.current.click()
    }
  }

  const send = async (event: ChangeEvent<HTMLInputElement>) => {
    const chosen = [...(event.target.files ?? [])]
    event.target.value = '' // the same file can be chosen again
    const replaces = replacing.current?.id
    const problems: string[] = []
    setErrors([])
    for (const file of chosen) {
      const problem = fileProblem(file)
      if (problem) {
        problems.push(problem)
        continue
      }
      setSending({ name: file.name, share: 0 })
      try {
        await upload.mutateAsync({ file, replaces, onProgress: (share) => setSending({ name: file.name, share }) })
      } catch (error) {
        problems.push(`“${file.name}”: ${messageOf(error)}`)
      }
    }
    setSending(null)
    setErrors(problems)
  }

  const download = async (file: Attachment) => {
    setErrors([])
    setLoadingId(file.id)
    try {
      saveFile(await downloadAttachment(owner, file.id), file.fileName)
    } catch (error) {
      setErrors([`“${file.fileName}”: ${messageOf(error)}`])
    } finally {
      setLoadingId(null)
    }
  }

  const doDelete = async () => {
    if (!deleting) return
    setErrors([])
    try {
      await remove.mutateAsync(deleting.id)
    } catch (error) {
      setErrors([`“${deleting.fileName}”: ${messageOf(error)}`])
    }
    setDeleting(null)
  }

  return (
    <Card aria-labelledby="files-title">
      <CardHeader
        title="Files"
        titleId="files-title"
        subtitle={canAdd ? ALLOWED_TEXT : undefined}
        actions={
          canAdd && (
            <Button size="sm" variant="secondary" icon={<Upload className="h-4 w-4" />} disabled={sending !== null} onClick={() => pick(null)}>
              Add files
            </Button>
          )
        }
      />
      <input ref={input} type="file" accept={ACCEPTED} onChange={(e) => void send(e)} aria-label="Choose files" tabIndex={-1} className="hidden" />

      {errors.length > 0 && (
        <div role="alert" className="mb-4 flex flex-col gap-1 rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm break-words text-critical-ink">
          {errors.map((text) => (
            <p key={text}>{text}</p>
          ))}
        </div>
      )}
      {sending && (
        <div className="mb-4 text-sm">
          <p className="mb-1 truncate text-ink-muted">Uploading {sending.name}…</p>
          <progress aria-label={`Uploading ${sending.name}`} value={sending.share} max={1} className="upload-progress block h-1.5 w-full" />
        </div>
      )}

      {files.isPending ? (
        <LoadingState label="Loading files…" />
      ) : files.isError ? (
        <ErrorState title="Could not load the files" message={files.error.message} onRetry={() => void files.refetch()} />
      ) : files.data.length === 0 ? (
        <p className="text-sm text-ink-subtle">No files yet.</p>
      ) : (
        <ul className="divide-y divide-line" aria-label="Files">
          {files.data.map((file) => {
            const Icon = TYPE_ICONS[file.type] ?? FileText
            return (
              <li key={file.id} className="flex items-start gap-3 py-3 first:pt-0 last:pb-0">
                <Icon className="mt-0.5 h-5 w-5 shrink-0 text-ink-muted" aria-hidden="true" />
                <div className="min-w-0 flex-1">
                  <p className="text-sm font-medium break-words text-ink">{file.fileName}</p>
                  <p className="text-xs text-ink-muted">
                    {FILE_TYPE_LABELS[file.type] ?? file.type} · {formatBytes(file.size)} · {file.uploadedBy.fullName},{' '}
                    <time dateTime={file.uploadedAt}>{formatDateTime(file.uploadedAt)}</time>
                  </p>
                </div>
                <div className="flex shrink-0">
                  <IconButton label={`Download ${file.fileName}`} className="h-8 w-8" disabled={loadingId === file.id} onClick={() => void download(file)}>
                    <Download className="h-4 w-4" />
                  </IconButton>
                  {file.canChange && (
                    <>
                      <IconButton label={`Replace ${file.fileName}`} className="h-8 w-8" disabled={sending !== null} onClick={() => pick(file)}>
                        <Replace className="h-4 w-4" />
                      </IconButton>
                      <IconButton label={`Delete ${file.fileName}`} className="h-8 w-8" onClick={() => setDeleting(file)}>
                        <Trash2 className="h-4 w-4" />
                      </IconButton>
                    </>
                  )}
                </div>
              </li>
            )
          })}
        </ul>
      )}

      <ConfirmDialog
        open={deleting !== null}
        title={`Delete "${deleting?.fileName ?? ''}"?`}
        message="The file is deleted for everybody and cannot be brought back."
        confirmLabel="Delete"
        destructive
        loading={remove.isPending}
        onConfirm={() => void doDelete()}
        onCancel={() => setDeleting(null)}
      />
    </Card>
  )
}
