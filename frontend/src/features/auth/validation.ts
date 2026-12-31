export interface LoginFormValues {
  email: string
  password: string
}

export type LoginFormErrors = Partial<Record<keyof LoginFormValues, string>>

// Pragmatic check; the backend's @Email validation is authoritative.
export const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function emailError(value: string): string | undefined {
  const email = value.trim()
  if (!email) return 'Email is required.'
  if (!EMAIL_PATTERN.test(email)) return 'Enter a valid email address.'
  if (email.length > 254) return 'Email is too long.'
  return undefined
}

export function validateLogin(values: LoginFormValues): LoginFormErrors {
  const errors: LoginFormErrors = {}
  const email = emailError(values.email)
  if (email) errors.email = email

  if (!values.password) errors.password = 'Password is required.'
  else if (values.password.length > 128) errors.password = 'Password is too long.'

  return errors
}

/** Mirrors the backend PasswordPolicy; the server check remains authoritative. */
export function passwordError(password: string): string | undefined {
  if (!password) return 'Password is required.'
  if (password.length < 8 || password.length > 64) return 'Password must be 8–64 characters.'
  if (new TextEncoder().encode(password).length > 72) return 'Password is too long.'
  if (/^\p{L}+$/u.test(password) || /^\d+$/.test(password)) return 'Password must mix letters with numbers or symbols.'
  return undefined
}
