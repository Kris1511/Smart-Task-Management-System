import type { Role } from '../../api/types'
import { EMAIL_PATTERN, passwordError } from '../auth/validation'

export { passwordError }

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
