import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import type { TimeEntry } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { TextField } from '../../components/ui/FormField'
import { useSaveTimeEntry } from './queries'
import { initialValues, toTimeEntryInput, validateTimeEntry, type TimeEntryErrors, type TimeEntryValues } from './timeEntryValues'

/** Enter time by hand on a task, or correct one of your entries. Mount only while open. */
export function TimeEntryDialog({ taskId, taskTitle, entry, onClose }: { taskId: number; taskTitle: string; entry?: TimeEntry; onClose: () => void }) {
  const save = useSaveTimeEntry()
  const [values, setValues] = useState<TimeEntryValues>(() => initialValues(entry, new Date()))
  const [errors, setErrors] = useState<TimeEntryErrors>({})
  const [formError, setFormError] = useState<string | null>(null)

  const set = (field: keyof TimeEntryValues) => (value: string) => {
    setValues((v) => ({ ...v, [field]: value }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = validateTimeEntry(values)
    setErrors(validation)
    if (Object.keys(validation).length > 0) return
    try {
      await save.mutateAsync({ target: entry ? { entryId: entry.id } : { taskId }, input: toTimeEntryInput(values, entry) })
      onClose()
    } catch (error) {
      if (error instanceof ApiError && Object.keys(error.fieldErrors).length > 0) setErrors(error.fieldErrors)
      else setFormError(error instanceof ApiError ? error.message : 'Something went wrong. Please try again.')
    }
  }

  return (
    <Dialog open onClose={onClose} title={entry ? 'Edit time' : 'Add time'} description={`On “${taskTitle}”`}>
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {formError && (
          <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
            {formError}
          </div>
        )}
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField label="Started" name="startedAt" type="datetime-local" required
            value={values.startedAt} onChange={(e) => set('startedAt')(e.target.value)} error={errors.startedAt} />
          <TextField label="Stopped" name="endedAt" type="datetime-local" required
            value={values.endedAt} onChange={(e) => set('endedAt')(e.target.value)} error={errors.endedAt} />
        </div>
        <TextField label="Note" name="note" maxLength={255} hint="Optional."
          value={values.note} onChange={(e) => set('note')(e.target.value)} error={errors.note} />
        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose} disabled={save.isPending}>
            Cancel
          </Button>
          <Button type="submit" loading={save.isPending}>
            {entry ? 'Save changes' : 'Add time'}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
