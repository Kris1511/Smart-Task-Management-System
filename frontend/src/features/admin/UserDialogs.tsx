import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import { ROLES, type Role, type UpdateUserRequest, type User } from '../../api/types'
import { listUserSignIns } from '../../api/users'
import { Button } from '../../components/ui/Button'
import { ConfirmDialog, Dialog } from '../../components/ui/Dialog'
import { SelectField, TextField } from '../../components/ui/FormField'
import { ROLE_LABELS } from '../../utils/format'
import { SignInHistory } from '../profile/SignInHistory'
import { useCreateUser, useDisableTwoFactor, useResetPassword, useUpdateUser } from './queries'
import { passwordError, validateUserForm, type UserFormErrors, type UserFormValues } from './userValidation'

const PASSWORD_HINT = '8–64 characters, mixing letters with numbers or symbols.'

/** Splits a failed request into field errors (shown under inputs) and a form-level message. */
function describeError(error: unknown): { fields: UserFormErrors; message: string | null } {
  if (!(error instanceof ApiError)) return { fields: {}, message: 'Something went wrong. Please try again.' }
  if (error.status === 409) return { fields: { email: error.message }, message: null }
  const fields = error.fieldErrors as UserFormErrors
  return { fields, message: Object.keys(fields).length > 0 ? null : error.message }
}

function FormAlert({ message }: { message: string | null }) {
  if (!message) return null
  return (
    <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
      {message}
    </div>
  )
}

function RoleOptions() {
  return (
    <>
      <option value="" disabled>
        Choose a role
      </option>
      {ROLES.map((role) => (
        <option key={role} value={role}>
          {ROLE_LABELS[role]}
        </option>
      ))}
    </>
  )
}

// ---------------------------------------------------------------------------
// Create
// ---------------------------------------------------------------------------

const EMPTY_FORM: UserFormValues = { fullName: '', email: '', password: '', role: '', jobTitle: '' }

export function CreateUserDialog({ open, onClose, onCreated }: { open: boolean; onClose: () => void; onCreated: (user: User) => void }) {
  const create = useCreateUser()
  const [values, setValues] = useState<UserFormValues>(EMPTY_FORM)
  const [errors, setErrors] = useState<UserFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)

  const close = () => {
    setValues(EMPTY_FORM)
    setErrors({})
    setFormError(null)
    create.reset()
    onClose()
  }

  const set = (field: keyof UserFormValues) => (value: string) => {
    setValues((v) => ({ ...v, [field]: value }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = validateUserForm(values, 'create')
    setErrors(validation)
    if (Object.keys(validation).length > 0) return
    try {
      const user = await create.mutateAsync({
        fullName: values.fullName.trim(),
        email: values.email.trim(),
        password: values.password,
        role: values.role as Role,
        jobTitle: values.jobTitle.trim() || undefined,
      })
      close()
      onCreated(user)
    } catch (error) {
      const { fields, message } = describeError(error)
      setErrors(fields)
      setFormError(message)
    }
  }

  return (
    <Dialog open={open} onClose={close} title="Add user" description="The person signs in with this email and the password you set.">
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        <FormAlert message={formError} />
        <TextField label="Full name" name="fullName" required maxLength={100} autoComplete="off"
          value={values.fullName} onChange={(e) => set('fullName')(e.target.value)} error={errors.fullName} />
        <TextField label="Email" name="email" type="email" required maxLength={254} autoComplete="off"
          value={values.email} onChange={(e) => set('email')(e.target.value)} error={errors.email} />
        <TextField label="Initial password" name="password" type="password" required autoComplete="new-password"
          hint={PASSWORD_HINT} value={values.password} onChange={(e) => set('password')(e.target.value)} error={errors.password} />
        <div className="grid gap-4 sm:grid-cols-2">
          <SelectField label="Role" name="role" required value={values.role} onChange={(e) => set('role')(e.target.value)} error={errors.role}>
            <RoleOptions />
          </SelectField>
          <TextField label="Job title" name="jobTitle" maxLength={100}
            value={values.jobTitle} onChange={(e) => set('jobTitle')(e.target.value)} error={errors.jobTitle} />
        </div>
        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={close} disabled={create.isPending}>
            Cancel
          </Button>
          <Button type="submit" loading={create.isPending}>
            Create user
          </Button>
        </div>
      </form>
    </Dialog>
  )
}

// ---------------------------------------------------------------------------
// Edit
// ---------------------------------------------------------------------------

/**
 * Edits name, job title, role and status. Admins cannot change their own role or deactivate
 * themselves — the controls are disabled here and the backend rejects it anyway.
 * Mount with `key={user.id}` so the form starts from the selected user.
 */
export function EditUserDialog({ user, isSelf, onClose, onSaved }: { user: User; isSelf: boolean; onClose: () => void; onSaved: (user: User) => void }) {
  const update = useUpdateUser()
  const [values, setValues] = useState<UserFormValues>({
    fullName: user.fullName,
    email: user.email,
    password: '',
    role: user.role,
    jobTitle: user.jobTitle ?? '',
  })
  const [active, setActive] = useState(user.active)
  const [errors, setErrors] = useState<UserFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [confirmingDeactivation, setConfirmingDeactivation] = useState(false)

  const set = (field: keyof UserFormValues) => (value: string) => {
    setValues((v) => ({ ...v, [field]: value }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  /** Only fields that actually changed are sent. */
  const changes = (): UpdateUserRequest => {
    const result: UpdateUserRequest = {}
    if (values.fullName.trim() !== user.fullName) result.fullName = values.fullName.trim()
    if (values.jobTitle.trim() !== (user.jobTitle ?? '')) result.jobTitle = values.jobTitle.trim()
    if (values.role !== user.role) result.role = values.role as Role
    if (active !== user.active) result.active = active
    return result
  }

  const save = async () => {
    setConfirmingDeactivation(false)
    const request = changes()
    if (Object.keys(request).length === 0) {
      onClose()
      return
    }
    try {
      onSaved(await update.mutateAsync({ id: user.id, changes: request }))
    } catch (error) {
      const { fields, message } = describeError(error)
      setErrors(fields)
      setFormError(message)
    }
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = validateUserForm(values, 'edit')
    setErrors(validation)
    if (Object.keys(validation).length > 0) return
    if (user.active && !active) setConfirmingDeactivation(true)
    else void save()
  }

  const sessionNote = values.role !== user.role || (user.active && !active)

  return (
    <>
      <Dialog open onClose={onClose} title={`Edit ${user.fullName}`} description={user.email}>
        <form noValidate onSubmit={submit} className="flex flex-col gap-4">
          <FormAlert message={formError} />
          <TextField label="Full name" name="fullName" required maxLength={100}
            value={values.fullName} onChange={(e) => set('fullName')(e.target.value)} error={errors.fullName} />
          <TextField label="Job title" name="jobTitle" maxLength={100}
            value={values.jobTitle} onChange={(e) => set('jobTitle')(e.target.value)} error={errors.jobTitle} />
          <div className="grid gap-4 sm:grid-cols-2">
            <SelectField label="Role" name="role" required disabled={isSelf} value={values.role}
              hint={isSelf ? 'You cannot change your own role.' : undefined}
              onChange={(e) => set('role')(e.target.value)} error={errors.role}>
              <RoleOptions />
            </SelectField>
            <SelectField label="Status" name="active" disabled={isSelf} value={active ? 'true' : 'false'}
              hint={isSelf ? 'You cannot deactivate your own account.' : undefined}
              onChange={(e) => setActive(e.target.value === 'true')}>
              <option value="true">Active</option>
              <option value="false">Inactive</option>
            </SelectField>
          </div>
          {sessionNote && (
            <p className="rounded-lg bg-page px-3 py-2 text-xs text-ink-muted">
              Saving signs this person out everywhere.
            </p>
          )}
          <div className="mt-2 flex justify-end gap-2">
            <Button variant="secondary" onClick={onClose} disabled={update.isPending}>
              Cancel
            </Button>
            <Button type="submit" loading={update.isPending}>
              Save changes
            </Button>
          </div>
        </form>
      </Dialog>
      <ConfirmDialog
        open={confirmingDeactivation}
        title={`Deactivate ${user.fullName}?`}
        message="They will no longer be able to sign in. Their projects and tasks are kept, and you can reactivate the account later."
        confirmLabel="Deactivate"
        destructive
        loading={update.isPending}
        onConfirm={() => void save()}
        onCancel={() => setConfirmingDeactivation(false)}
      />
    </>
  )
}

// ---------------------------------------------------------------------------
// Reset password
// ---------------------------------------------------------------------------

/** Mount with `key={user.id}`. */
export function ResetPasswordDialog({ user, onClose, onDone }: { user: User; onClose: () => void; onDone: (user: User) => void }) {
  const reset = useResetPassword()
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [errors, setErrors] = useState<{ password?: string; confirm?: string }>({})
  const [formError, setFormError] = useState<string | null>(null)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = {
      password: passwordError(password),
      confirm: confirm !== password ? 'Passwords do not match.' : undefined,
    }
    setErrors(validation)
    if (validation.password || validation.confirm) return
    try {
      await reset.mutateAsync({ id: user.id, password })
      onDone(user)
    } catch (error) {
      setFormError(error instanceof ApiError ? error.message : 'Something went wrong. Please try again.')
    }
  }

  return (
    <Dialog open onClose={onClose} title="Reset password" description={`Set a new password for ${user.fullName}. They will be signed out everywhere.`}>
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        <FormAlert message={formError} />
        <TextField label="New password" name="newPassword" type="password" required autoComplete="new-password" hint={PASSWORD_HINT}
          value={password} onChange={(e) => setPassword(e.target.value)} error={errors.password} />
        <TextField label="Confirm new password" name="confirmPassword" type="password" required autoComplete="new-password"
          value={confirm} onChange={(e) => setConfirm(e.target.value)} error={errors.confirm} />
        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose} disabled={reset.isPending}>
            Cancel
          </Button>
          <Button type="submit" loading={reset.isPending}>
            Reset password
          </Button>
        </div>
      </form>
    </Dialog>
  )
}

// ---------------------------------------------------------------------------
// Two-factor sign-in and sign-in history
// ---------------------------------------------------------------------------

/** For somebody who cannot get the codes any more. */
export function DisableTwoFactorDialog({ user, onClose, onDone }: { user: User; onClose: () => void; onDone: (user: User) => void }) {
  const disable = useDisableTwoFactor()
  return (
    <ConfirmDialog
      open
      title="Turn off two-factor sign-in?"
      message={
        disable.isError ? (
          <span role="alert" className="text-critical-ink">
            {disable.error.message}
          </span>
        ) : (
          `${user.fullName} can then sign in with the password alone, and is told by email. Do this only if you are sure who is asking.`
        )
      }
      confirmLabel="Turn off"
      destructive
      loading={disable.isPending}
      onConfirm={() => disable.mutate(user.id, { onSuccess: onDone })}
      onCancel={onClose}
    />
  )
}

export function SignInHistoryDialog({ user, onClose }: { user: User; onClose: () => void }) {
  return (
    <Dialog open onClose={onClose} title="Sign-in history" description={`Attempts to sign in as ${user.fullName}, newest first.`}>
      <div className="max-h-[60vh] overflow-y-auto">
        <SignInHistory queryKey={['admin', 'sign-ins', user.id]} load={(page, size) => listUserSignIns(user.id, page, size)} />
      </div>
    </Dialog>
  )
}
