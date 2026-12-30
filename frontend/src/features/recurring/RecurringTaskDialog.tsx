import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import { TASK_PRIORITIES, type RecurringTask } from '../../api/types'
import { browserTimeZone } from '../../api/dashboard'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { SelectField, TextAreaField, TextField } from '../../components/ui/FormField'
import { LoadingState } from '../../components/ui/States'
import { PRIORITY_LABELS } from '../../utils/format'
import { toISODate } from '../calendar/calendarDates'
import { useProjectMembers, useProjects } from '../projects/queries'
import { useCreateRecurringTask, useUpdateRecurringTask } from './queries'
import {
  initialValues,
  scheduleOf,
  toRecurringTaskInput,
  validateRecurringTask,
  type RecurringTaskErrors,
  type RecurringTaskValues,
} from './recurringTaskValues'
import { describeSchedule } from './schedule'

/** Create (no `rule`) or change a recurring task. Mount only while open. */
export function RecurringTaskDialog({ rule, projectId, onClose, onSaved }: { rule?: RecurringTask; projectId?: number; onClose: () => void; onSaved: (rule: RecurringTask) => void }) {
  const create = useCreateRecurringTask()
  const update = useUpdateRecurringTask()
  const saving = create.isPending || update.isPending
  const [today] = useState(() => toISODate(new Date()))
  const [values, setValues] = useState<RecurringTaskValues>(() => initialValues(rule, projectId, today))
  const [errors, setErrors] = useState<RecurringTaskErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const timeZone = rule?.timeZone ?? browserTimeZone()

  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })
  const manageable = (projects.data?.content ?? []).filter((p) => p.canManage && !p.archived)
  const members = useProjectMembers(Number(values.projectId), Boolean(values.projectId))
  const assignable = (members.data ?? []).filter((m) => m.active)
  const keepCurrent = rule?.assignee && !assignable.some((m) => m.userId === rule.assignee?.id) ? rule.assignee : null

  const set = (field: keyof RecurringTaskValues) => (event: { target: { value: string } }) => {
    const { value } = event.target
    setValues((v) => ({ ...v, [field]: value, ...(field === 'projectId' ? { assigneeUserId: '' } : {}) }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = validateRecurringTask(values, rule ? undefined : today)
    setErrors(validation)
    if (Object.keys(validation).length > 0) return
    const input = toRecurringTaskInput(values, timeZone, rule?.version)
    try {
      onSaved(rule ? await update.mutateAsync({ id: rule.id, input }) : await create.mutateAsync(input))
    } catch (error) {
      if (error instanceof ApiError && Object.keys(error.fieldErrors).length > 0) {
        const { estimatedMinutes, timeZone: zone, ...fields } = error.fieldErrors
        setErrors({ ...fields, estimate: estimatedMinutes } as RecurringTaskErrors)
        if (zone) setFormError(zone)
      } else {
        setFormError(error instanceof ApiError ? error.message : 'Something went wrong. Please try again.')
      }
    }
  }

  const title = rule ? 'Edit recurring task' : 'New recurring task'
  if (!rule && projects.isPending) {
    return (
      <Dialog open onClose={onClose} title={title}>
        <LoadingState label="Loading projects…" />
      </Dialog>
    )
  }
  if (!rule && manageable.length === 0) {
    return (
      <Dialog open onClose={onClose} title={title}>
        <p className="text-sm text-ink-muted">
          {projects.isError
            ? 'Your projects could not be loaded. Close this and try again.'
            : 'You can add recurring tasks only to active projects you own or manage.'}
        </p>
        <div className="mt-6 flex justify-end">
          <Button variant="secondary" onClick={onClose}>
            Close
          </Button>
        </div>
      </Dialog>
    )
  }

  const schedule = scheduleOf(values)
  const readable = values.startDate && Number.isInteger(schedule.interval) && schedule.interval > 0
  return (
    <Dialog
      open
      onClose={onClose}
      title={title}
      description={rule ? `In ${rule.project.name}. Changes apply to future tasks; those already created stay as they are.` : 'A new task is created for every date.'}
    >
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {formError && (
          <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
            {formError}
          </div>
        )}
        {!rule && (
          <SelectField label="Project" name="projectId" required value={values.projectId} onChange={set('projectId')} error={errors.projectId}>
            <option value="">Choose a project…</option>
            {manageable.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </SelectField>
        )}
        <TextField label="Title" name="title" required maxLength={200} value={values.title} onChange={set('title')} error={errors.title} />
        <TextAreaField label="Description" name="description" maxLength={5000} value={values.description} onChange={set('description')} error={errors.description} />

        <fieldset className="flex flex-col gap-4 rounded-xl border border-line p-4">
          <legend className="px-1 text-sm font-medium text-ink">When</legend>
          <SelectField label="Repeats" name="repeats" value={values.repeats} onChange={set('repeats')}>
            <option value="DAILY">Every day</option>
            <option value="WEEKLY">Every week</option>
            <option value="MONTHLY">Every month</option>
            <option value="CUSTOM">Custom…</option>
          </SelectField>
          {values.repeats === 'CUSTOM' && (
            <div className="grid grid-cols-2 gap-4">
              <TextField label="Every" name="interval" type="number" min={1} max={365} required value={values.interval} onChange={set('interval')} error={errors.interval} />
              <SelectField label="Unit" name="unit" value={values.unit} onChange={set('unit')}>
                <option value="DAILY">Days</option>
                <option value="WEEKLY">Weeks</option>
                <option value="MONTHLY">Months</option>
              </SelectField>
            </div>
          )}
          <div className="grid gap-4 sm:grid-cols-2">
            <TextField label="First date" name="startDate" type="date" required value={values.startDate} onChange={set('startDate')} error={errors.startDate} />
            <TextField label="Last date" name="endDate" type="date" hint="Empty = no end." value={values.endDate} onChange={set('endDate')} error={errors.endDate} />
          </div>
          <TextField label="Create the task … days before it is due" name="createDaysBefore" type="number" min={0} max={30} required
            hint="0 = at the start of the day it is due." value={values.createDaysBefore} onChange={set('createDaysBefore')} error={errors.createDaysBefore} />
          <p className="text-sm text-ink-muted" aria-live="polite">
            {readable ? `${describeSchedule({ ...schedule, startDate: values.startDate })}. Time zone: ${timeZone}.` : ' '}
          </p>
        </fieldset>

        <SelectField label="Assignee" name="assigneeUserId" value={values.assigneeUserId} disabled={!values.projectId || members.isPending}
          hint={!values.projectId ? 'Choose a project first.' : 'If this person has left the project, new tasks are created unassigned.'}
          onChange={set('assigneeUserId')} error={errors.assigneeUserId}>
          <option value="">Unassigned</option>
          {keepCurrent && <option value={keepCurrent.id}>{keepCurrent.fullName} (inactive)</option>}
          {assignable.map((m) => (
            <option key={m.userId} value={m.userId}>
              {m.fullName}
            </option>
          ))}
        </SelectField>
        <div className="grid gap-4 sm:grid-cols-2">
          <SelectField label="Priority" name="priority" value={values.priority} onChange={set('priority')}>
            {TASK_PRIORITIES.map((p) => (
              <option key={p} value={p}>
                {PRIORITY_LABELS[p]}
              </option>
            ))}
          </SelectField>
          <TextField label="Estimate (hours)" name="estimate" type="number" min={0} step="any" inputMode="decimal" hint="Optional, e.g. 1.5."
            value={values.estimate} onChange={set('estimate')} error={errors.estimate} />
        </div>
        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" loading={saving}>
            {rule ? 'Save changes' : 'Create recurring task'}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
