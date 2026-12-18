export interface LoginFormValues {
  email: string
  password: string
}

export type LoginFormErrors = Partial<Record<keyof LoginFormValues, string>>

// Pragmatic check; the backend's @Email validation is authoritative.
export const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function validateLogin(values: LoginFormValues): LoginFormErrors {
  const errors: LoginFormErrors = {}
  const email = values.email.trim()

  if (!email) errors.email = 'Email is required.'
  else if (!EMAIL_PATTERN.test(email)) errors.email = 'Enter a valid email address.'
  else if (email.length > 254) errors.email = 'Email is too long.'

  if (!values.password) errors.password = 'Password is required.'
  else if (values.password.length > 128) errors.password = 'Password is too long.'

  return errors
}
