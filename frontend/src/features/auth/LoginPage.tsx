import { Eye, EyeOff } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router'
import { loginWithCode, resendLoginCode } from '../../api/auth'
import { ApiError } from '../../api/client'
import type { TwoFactorChallenge } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { TextField } from '../../components/ui/FormField'
import { DEMO_MODE } from '../../config/app'
import { SessionRestoring } from '../../routes/guards'
import { useAuth } from './AuthContext'
import { FormAlert, SignInLayout } from './SignInLayout'
import { TwoFactorCodeForm } from './TwoFactorCodeForm'
import { validateLogin, type LoginFormErrors, type LoginFormValues } from './validation'

/** What other pages can hand over: where to go afterwards, and a message about what happened before. */
export interface LoginPageState {
  from?: string
  notice?: string
}

export function LoginPage() {
  const { state, login, applySession } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const { from = '/dashboard', notice } = (location.state as LoginPageState | null) ?? {}

  const [values, setValues] = useState<LoginFormValues>({ email: '', password: '' })
  const [errors, setErrors] = useState<LoginFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [showPassword, setShowPassword] = useState(false)
  const [challenge, setChallenge] = useState<TwoFactorChallenge | null>(null)

  if (state.status === 'loading') return <SessionRestoring />
  if (state.status === 'authenticated') return <Navigate to={from} replace />

  const update = (field: keyof LoginFormValues) => (value: string) => {
    setValues((v) => ({ ...v, [field]: value }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  /** Back to the first step, with an empty password. */
  const startAgain = (message: string | null) => {
    setChallenge(null)
    setValues((v) => ({ ...v, password: '' }))
    setFormError(message)
  }

  const onSubmit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = validateLogin(values)
    setErrors(validation)
    if (Object.keys(validation).length > 0) return

    setSubmitting(true)
    try {
      const codeNeeded = await login(values.email.trim(), values.password)
      if (codeNeeded) setChallenge(codeNeeded)
      else navigate(from, { replace: true })
    } catch (error) {
      // Generic message: never reveal whether the email exists (SRS §9).
      if (error instanceof ApiError && (error.status === 401 || error.status === 400)) {
        setFormError('Invalid email or password.')
      } else if (error instanceof ApiError) {
        setFormError(error.message)
      } else {
        setFormError('Something went wrong. Please try again.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  if (challenge) {
    return (
      <SignInLayout
        title="Enter your code"
        description={
          <>
            We sent a 6-digit code to <span className="font-medium break-words text-ink">{values.email.trim()}</span>.
          </>
        }
      >
        <TwoFactorCodeForm
          className="mt-8 animate-rise"
          challenge={challenge}
          submitLabel="Sign in"
          onSubmit={async (code) => {
            applySession(await loginWithCode(challenge.challenge, code))
            navigate(from, { replace: true })
          }}
          onResend={() => resendLoginCode(challenge.challenge)}
          onExpired={startAgain}
          onCancel={() => startAgain(null)}
          cancelLabel="Back to sign-in"
        />
      </SignInLayout>
    )
  }

  return (
    <SignInLayout title="Sign in to your account" description="Use the email and password provided by your administrator.">
      {DEMO_MODE && (
        <p role="note" className="mt-6 rounded-lg border border-warning/50 bg-warning/10 px-3 py-2 text-xs text-ink">
          <strong>Demo mode:</strong> sign in with <code>admin@demo.local</code>, <code>pm@demo.local</code> or{' '}
          <code>employee@demo.local</code> and password <code>Demo@12345</code>.
        </p>
      )}
      {notice && !formError && (
        <p role="status" className="mt-6 animate-pop rounded-lg border border-good/30 bg-good/5 px-3 py-2 text-sm text-ink">
          {notice}
        </p>
      )}

      <form noValidate onSubmit={onSubmit} className="mt-8 flex animate-rise flex-col gap-5" aria-describedby={formError ? 'login-error' : undefined}>
        <FormAlert id="login-error" message={formError} />

        <TextField
          label="Email"
          type="email"
          name="email"
          autoComplete="username"
          required
          value={values.email}
          onChange={(e) => update('email')(e.target.value)}
          error={errors.email}
          className="h-12"
          placeholder="you@company.com"
        />

        <div className="relative">
          <TextField
            label="Password"
            type={showPassword ? 'text' : 'password'}
            name="password"
            autoComplete="current-password"
            required
            value={values.password}
            onChange={(e) => update('password')(e.target.value)}
            error={errors.password}
            className="h-12 pr-12"
          />
          <button
            type="button"
            onClick={() => setShowPassword((v) => !v)}
            aria-label={showPassword ? 'Hide password' : 'Show password'}
            aria-pressed={showPassword}
            className="absolute top-[34px] right-2 flex h-8 w-8 items-center justify-center rounded-full text-ink-muted transition-colors hover:bg-page hover:text-ink"
          >
            {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
          </button>
        </div>

        <Button type="submit" loading={submitting} className="mt-2 h-12 w-full">
          Sign in
        </Button>
        <Link to="/forgot-password" className="self-center text-sm font-medium text-brand-600 hover:underline">
          Forgot your password?
        </Link>
      </form>
    </SignInLayout>
  )
}
