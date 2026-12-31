import { useMutation } from '@tanstack/react-query'
import { KeyRound, UserRound } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { changePassword, updateProfile, type ProfileInput } from '../../api/auth'
import { ApiError } from '../../api/client'
import type { User } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { TextField } from '../../components/ui/FormField'
import { SuccessNotice } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { ROLE_LABELS } from '../../utils/format'
import { useAuth } from '../auth/AuthContext'
import { passwordError } from '../auth/validation'
import { ProfileTabs } from './ProfileTabs'

/** Your own account: name and job title, and password. Email and role are managed by an administrator. */
export function ProfilePage() {
  const { state } = useAuth()
  if (state.status !== 'authenticated') return null
  const user = state.user

  return (
    <div>
      <PageHeader
        title="My profile"
        description={
          <>
            Your account details. Preferences are in <Link to="/settings" className="text-brand-600 hover:underline">Settings</Link>.
          </>
        }
      />
      <ProfileTabs />
      <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
        <div className="flex flex-col gap-4">
          <Card>
            <div className="flex items-center gap-4">
              <Avatar name={user.fullName} className="h-14 w-14 text-lg" />
              <dl className="grid min-w-0 gap-1 text-sm">
                <div>
                  <dt className="sr-only">Name</dt>
                  <dd className="truncate text-base font-semibold text-ink">{user.fullName}</dd>
                </div>
                <div>
                  <dt className="sr-only">Email</dt>
                  <dd className="truncate text-ink-muted">{user.email}</dd>
                </div>
                <div>
                  <dt className="sr-only">Role</dt>
                  <dd className="text-ink-muted">{ROLE_LABELS[user.role]}</dd>
                </div>
              </dl>
            </div>
            <p className="mt-4 text-xs text-ink-muted">Ask an administrator if your email address or role needs to change.</p>
          </Card>
          <ProfileForm user={user} />
        </div>
        <PasswordForm />
      </div>
    </div>
  )
}

function ProfileForm({ user }: { user: User }) {
  const { updateUser } = useAuth()
  const [fullName, setFullName] = useState(user.fullName)
  const [jobTitle, setJobTitle] = useState(user.jobTitle ?? '')
  const [errors, setErrors] = useState<{ fullName?: string; jobTitle?: string }>({})
  const [saved, setSaved] = useState<string | null>(null)
  const save = useMutation({ mutationFn: (input: ProfileInput) => updateProfile(input), onSuccess: updateUser })

  const submit = (event: FormEvent) => {
    event.preventDefault()
    setSaved(null)
    const next: typeof errors = {}
    const name = fullName.trim()
    if (!name) next.fullName = 'Full name is required.'
    else if (name.length > 100) next.fullName = 'Full name must be at most 100 characters.'
    if (jobTitle.trim().length > 100) next.jobTitle = 'Job title must be at most 100 characters.'
    setErrors(next)
    if (Object.keys(next).length > 0) return
    save.mutate(
      { fullName: name, jobTitle: jobTitle.trim() },
      {
        onSuccess: () => setSaved('Profile saved.'),
        onError: (error) => {
          if (error instanceof ApiError) setErrors(error.fieldErrors)
        },
      },
    )
  }

  const unchanged = fullName.trim() === user.fullName && jobTitle.trim() === (user.jobTitle ?? '')

  return (
    <Card>
      <CardHeader title={<span className="flex items-center gap-2"><UserRound className="h-4 w-4 text-ink-muted" aria-hidden="true" />Profile</span>} />
      <SuccessNotice message={saved} onDismiss={() => setSaved(null)} />
      <form noValidate onSubmit={submit} className="mt-2 flex flex-col gap-4">
        <TextField
          label="Full name"
          required
          autoComplete="name"
          maxLength={100}
          value={fullName}
          error={errors.fullName}
          onChange={(e) => setFullName(e.target.value)}
        />
        <TextField
          label="Job title"
          autoComplete="organization-title"
          maxLength={100}
          value={jobTitle}
          error={errors.jobTitle}
          hint="Shown to people in your projects."
          onChange={(e) => setJobTitle(e.target.value)}
        />
        {save.isError && !(save.error instanceof ApiError && Object.keys(save.error.fieldErrors).length > 0) && (
          <p role="alert" className="text-sm text-critical-ink">
            {save.error instanceof ApiError ? save.error.message : 'Could not save your profile. Please try again.'}
          </p>
        )}
        <div>
          <Button type="submit" loading={save.isPending} disabled={unchanged}>
            Save profile
          </Button>
        </div>
      </form>
    </Card>
  )
}

type PasswordErrors = Partial<Record<'current' | 'next' | 'confirm', string>>

function PasswordForm() {
  const { applySession } = useAuth()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [errors, setErrors] = useState<PasswordErrors>({})
  const [done, setDone] = useState<string | null>(null)
  const change = useMutation({
    mutationFn: ({ currentPassword, newPassword }: { currentPassword: string; newPassword: string }) =>
      changePassword(currentPassword, newPassword),
    onSuccess: applySession,
  })

  const submit = (event: FormEvent) => {
    event.preventDefault()
    setDone(null)
    const found: PasswordErrors = {}
    if (!current) found.current = 'Enter your current password.'
    const nextError = passwordError(next)
    if (nextError) found.next = nextError
    else if (next === current) found.next = 'New password must be different from the current one.'
    if (!found.next && confirm !== next) found.confirm = 'Passwords do not match.'
    setErrors(found)
    if (Object.keys(found).length > 0) return
    change.mutate(
      { currentPassword: current, newPassword: next },
      {
        onSuccess: () => {
          setCurrent('')
          setNext('')
          setConfirm('')
          setDone('Password changed. You have been signed out on your other devices.')
        },
        onError: (error) => {
          if (error instanceof ApiError) {
            setErrors({ current: error.fieldErrors.currentPassword, next: error.fieldErrors.newPassword })
          }
        },
      },
    )
  }

  // Errors about a field are shown next to it; anything else (e.g. too many attempts) here.
  const serverError = !change.isError
    ? null
    : !(change.error instanceof ApiError)
      ? 'Could not change your password. Please try again.'
      : Object.keys(change.error.fieldErrors).length === 0
        ? change.error.message
        : null

  return (
    <Card className="self-start">
      <CardHeader
        title={<span className="flex items-center gap-2"><KeyRound className="h-4 w-4 text-ink-muted" aria-hidden="true" />Change password</span>}
        subtitle="Changing it signs you out everywhere else."
      />
      <SuccessNotice message={done} onDismiss={() => setDone(null)} />
      <form noValidate onSubmit={submit} className="mt-2 flex flex-col gap-4">
        <TextField
          label="Current password"
          type="password"
          required
          autoComplete="current-password"
          value={current}
          error={errors.current}
          onChange={(e) => setCurrent(e.target.value)}
        />
        <TextField
          label="New password"
          type="password"
          required
          autoComplete="new-password"
          value={next}
          error={errors.next}
          hint="8–64 characters, mixing letters with numbers or symbols."
          onChange={(e) => setNext(e.target.value)}
        />
        <TextField
          label="Confirm new password"
          type="password"
          required
          autoComplete="new-password"
          value={confirm}
          error={errors.confirm}
          onChange={(e) => setConfirm(e.target.value)}
        />
        {serverError && (
          <p role="alert" className="text-sm text-critical-ink">
            {serverError}
          </p>
        )}
        <div>
          <Button type="submit" loading={change.isPending}>
            Change password
          </Button>
        </div>
      </form>
    </Card>
  )
}
