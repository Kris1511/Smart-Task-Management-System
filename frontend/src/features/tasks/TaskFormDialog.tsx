import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import { TASK_PRIORITIES, TASK_STATUSES, type Task, type TaskInput } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { SelectField, TextAreaField, TextField } from '../../components/ui/FormField'
import { LoadingState } from '../../components/ui/States'
import { minutesToHoursText } from '../../utils/duration'
import { instantToDueDate, PRIORITY_LABELS, STATUS_LABELS } from '../../utils/format'
import { useProjectMembers, useProjects } from '../projects/queries'
import { CompleteAnywayDialog } from './CompleteAnywayDialog'
import { useCreateTask, useUpdateTask } from './queries'
import { isWaitingError, statusChoices } from './taskStatus'
import { toTaskInput, validateTask, type TaskFormErrors, type TaskFormValues } from './taskValidation'

/**
 * Create (no `task`) or edit a task. Mount only while open, with a `key`, so the form starts from the
 * right values. When creating, `projectId` preselects a project (e.g. from the project page).
 */
export function TaskFormDialog({ task, projectId, onClose, onSaved }: { task?: Task; projectId?: number; onClose: () => void; onSaved: (task: Task) => void }) {
  const creating = !task
  const create = useCreateTask()
  const update = useUpdateTask()
  const saving = create.isPending || update.isPending
  const [values, setValues] = useState<TaskFormValues>({
    projectId: String(task?.project.id ?? projectId ?? ''),
    title: task?.title ?? '',
    description: task?.description ?? '',
    assigneeUserId: task?.assignee ? String(task.assignee.id) : '',
    status: task?.status ?? 'TODO',
    priority: task?.priority ?? 'MEDIUM',
    dueDate: task?.dueAt ? instantToDueDate(task.dueAt) : '',
    estimate: minutesToHoursText(task?.estimatedMinutes),
  })
  const [errors, setErrors] = useState<TaskFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  /** Set while a manager is asked whether to complete a task that still waits for others. */
  const [waiting, setWaiting] = useState<string | null>(null)

  // Projects the user may add tasks to: those they manage and that are not archived.
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })
  const manageable = (projects.data?.content ?? []).filter((p) => p.canManage && !p.archived)
  const members = useProjectMembers(Number(values.projectId), Boolean(values.projectId))
  const assignable = (members.data ?? []).filter((m) => m.active)
  // Keep a current assignee who is no longer active selectable, so editing does not silently drop them.
  const keepCurrent = task?.assignee && !assignable.some((m) => m.userId === task.assignee?.id) ? task.assignee : null

  const set = (field: keyof TaskFormValues) => (value: string) => {
    setValues((v) => ({ ...v, [field]: value, ...(field === 'projectId' ? { assigneeUserId: '' } : {}) }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const validation = validateTask(values, creating)
    setErrors(validation)
    if (Object.keys(validation).length > 0) return
    void save(toTaskInput(values))
  }

  const save = async (input: TaskInput, overrideDependencies?: true) => {
    setFormError(null)
    try {
      onSaved(
        task
          ? await update.mutateAsync({ id: task.id, input: { ...input, version: task.version, overrideDependencies } })
          : await create.mutateAsync({ ...input, projectId: Number(values.projectId) }),
      )
    } catch (error) {
      setWaiting(null)
      if (isWaitingError(error)) {
        setWaiting(error.message)
      } else if (error instanceof ApiError && Object.keys(error.fieldErrors).length > 0) {
        const { estimatedMinutes, dueAt, ...fields } = error.fieldErrors
        setErrors({ ...fields, estimate: estimatedMinutes, dueDate: dueAt } as TaskFormErrors)
      } else {
        setFormError(error instanceof ApiError ? error.message : 'Something went wrong. Please try again.')
      }
    }
  }

  if (creating && projects.isPending) {
    return (
      <Dialog open onClose={onClose} title="New task">
        <LoadingState label="Loading projects…" />
      </Dialog>
    )
  }

  if (creating && manageable.length === 0) {
    return (
      <Dialog open onClose={onClose} title="New task">
        <p className="text-sm text-ink-muted">
          {projects.isError
            ? 'Your projects could not be loaded. Close this and try again.'
            : 'You can add tasks only to active projects you own or manage. Create a project first, or ask its owner to make you a manager.'}
        </p>
        <div className="mt-6 flex justify-end">
          <Button variant="secondary" onClick={onClose}>
            Close
          </Button>
        </div>
      </Dialog>
    )
  }

  return (
    <Dialog open onClose={onClose} title={task ? 'Edit task' : 'New task'} description={task ? `In ${task.project.name}` : undefined}>
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {formError && (
          <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
            {formError}
          </div>
        )}
        {creating && (
          <SelectField label="Project" name="projectId" required value={values.projectId}
            onChange={(e) => set('projectId')(e.target.value)} error={errors.projectId}>
            <option value="">Choose a project…</option>
            {manageable.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </SelectField>
        )}
        <TextField label="Title" name="title" required maxLength={200}
          value={values.title} onChange={(e) => set('title')(e.target.value)} error={errors.title} />
        <TextAreaField label="Description" name="description" maxLength={5000}
          value={values.description} onChange={(e) => set('description')(e.target.value)} error={errors.description} />
        <SelectField label="Assignee" name="assigneeUserId" value={values.assigneeUserId}
          disabled={!values.projectId || members.isPending}
          hint={!values.projectId ? 'Choose a project first.' : 'Only active members of the project can be assigned.'}
          onChange={(e) => set('assigneeUserId')(e.target.value)} error={errors.assigneeUserId}>
          <option value="">Unassigned</option>
          {keepCurrent && <option value={keepCurrent.id}>{keepCurrent.fullName} (inactive)</option>}
          {assignable.map((m) => (
            <option key={m.userId} value={m.userId}>
              {m.fullName}
            </option>
          ))}
        </SelectField>
        <div className="grid gap-4 sm:grid-cols-2">
          <SelectField label="Status" name="status" value={values.status} onChange={(e) => set('status')(e.target.value)}>
            {(task ? statusChoices(task) : TASK_STATUSES).map((s) => (
              <option key={s} value={s}>
                {STATUS_LABELS[s]}
              </option>
            ))}
          </SelectField>
          <SelectField label="Priority" name="priority" value={values.priority} onChange={(e) => set('priority')(e.target.value)}>
            {TASK_PRIORITIES.map((p) => (
              <option key={p} value={p}>
                {PRIORITY_LABELS[p]}
              </option>
            ))}
          </SelectField>
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField label="Due date" name="dueDate" type="date" hint="Due by the end of this day, in your timezone."
            value={values.dueDate} onChange={(e) => set('dueDate')(e.target.value)} error={errors.dueDate} />
          <TextField label="Estimate (hours)" name="estimate" type="number" min={0} step="any" inputMode="decimal" hint="Optional, e.g. 1.5."
            value={values.estimate} onChange={(e) => set('estimate')(e.target.value)} error={errors.estimate} />
        </div>
        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" loading={saving}>
            {task ? 'Save changes' : 'Create task'}
          </Button>
        </div>
      </form>
      {waiting && (
        <CompleteAnywayDialog
          message={waiting}
          loading={saving}
          onConfirm={() => void save(toTaskInput(values), true)}
          onCancel={() => setWaiting(null)}
        />
      )}
    </Dialog>
  )
}
