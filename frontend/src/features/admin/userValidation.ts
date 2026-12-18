import type { Role } from '../../api/types'
import { EMAIL_PATTERN } from '../auth/validation'

/** Mirrors the backend PasswordPolicy; the server check remains authoritative. */
export function passwordError(password: string): string | undefined {
  if (!password) return 'Password is required.'
  if (password.length < 8 || password.length > 64) return 'Password must be 8–64 characters.'
  if (new TextEncoder().encode(password).length > 72) return 'Password is too long.'
  if (/^\p{L}+$/u.test(password) || /^\d+$/.test(password)) return 'Password must mix letters with numbers or symbols.'
  return undefined
}

export interface UserFormValues {
  fullName: string
  email: string
  password: string
  role: Role | ''
  jobTitle: string
}

export type UserFormErrors = Partial<Record<keyof UserFormValues, string>>

export function validateUserForm(values: UserFormValues, mode: 'create' | 'edit'): UserFormErrors {
  const errors: UserFormErrors = {}
  const fullName = values.fullName.trim()
  if (!fullName) errors.fullName = 'Full name is required.'
  else if (fullName.length > 100) errors.fullName = 'Full name must be at most 100 characters.'

  if (values.jobTitle.trim().length > 100) errors.jobTitle = 'Job title must be at most 100 characters.'
  if (!values.role) errors.role = 'Choose a role.'

  if (mode === 'create') {
    const email = values.email.trim()
    if (!email) errors.email = 'Email is required.'
    else if (!EMAIL_PATTERN.test(email) || email.length > 254) errors.email = 'Enter a valid email address.'
    const pwError = passwordError(values.password)
    if (pwError) errors.password = pwError
  }
  return errors
}
