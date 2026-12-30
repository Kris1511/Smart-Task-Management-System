import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import { PROJECT_STATUSES, type Project } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { SelectField, TextAreaField, TextField } from '../../components/ui/FormField'
import { PROJECT_STATUS_LABELS } from '../../utils/format'
import { toProjectInput, validateProject, type ProjectFormErrors, type ProjectFormValues } from './projectValidation'
import { useCreateProject, useUpdateProject } from './queries'

/**
 * Create (no `project`) or edit a project. Mount only while open, with `key={project?.id ?? 'new'}`,
 * so the form starts from the right values.
 */
export function ProjectFormDialog({ project, onClose, onSaved }: { project?: Project; onClose: () => void; onSaved: (project: Project) => void }) {
  const create = useCreateProject()
  const update = useUpdateProject()
  // The version the form was opened with, even if the page behind it is reloaded meanwhile.
  const [version] = useState(project?.version ?? 0)
  const saving = create.isPending || update.isPending
  const [values, setValues] = useState<ProjectFormValues>({
    name: project?.name ?? '',
    description: project?.description ?? '',
    status: project?.status ?? 'ACTIVE',
    startDate: project?.startDate ?? '',
    endDate: project?.endDate ?? '',
  })
  const [errors, setErrors] = useState<ProjectFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)

  const set = (field: keyof ProjectFormValues) => (value: string) => {
    setValues((v) => ({ ...v, [field]: value }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = validateProject(values)
    setErrors(validation)
    if (Object.keys(validation).length > 0) return
    const input = toProjectInput(values)
    try {
      onSaved(project ? await update.mutateAsync({ id: project.id, input: { ...input, version } }) : await create.mutateAsync(input))
    } catch (error) {
      if (error instanceof ApiError && Object.keys(error.fieldErrors).length > 0) {
        setErrors(error.fieldErrors as ProjectFormErrors)
      } else {
        setFormError(error instanceof ApiError ? error.message : 'Something went wrong. Please try again.')
      }
    }
  }

  return (
    <Dialog
      open
      onClose={onClose}
      title={project ? 'Edit project' : 'New project'}
      description={project ? undefined : 'You will be the owner and can add members afterwards.'}
    >
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {formError && (
          <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
            {formError}
          </div>
        )}
        <TextField label="Project name" name="name" required maxLength={120}
          value={values.name} onChange={(e) => set('name')(e.target.value)} error={errors.name} />
        <TextAreaField label="Description" name="description" maxLength={2000}
          value={values.description} onChange={(e) => set('description')(e.target.value)} error={errors.description} />
        <SelectField label="Status" name="status" value={values.status} onChange={(e) => set('status')(e.target.value)}>
          {PROJECT_STATUSES.map((s) => (
            <option key={s} value={s}>
              {PROJECT_STATUS_LABELS[s]}
            </option>
          ))}
        </SelectField>
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField label="Start date" name="startDate" type="date"
            value={values.startDate} onChange={(e) => set('startDate')(e.target.value)} error={errors.startDate} />
          <TextField label="End date" name="endDate" type="date" min={values.startDate || undefined}
            value={values.endDate} onChange={(e) => set('endDate')(e.target.value)} error={errors.endDate} />
        </div>
        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" loading={saving}>
            {project ? 'Save changes' : 'Create project'}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
