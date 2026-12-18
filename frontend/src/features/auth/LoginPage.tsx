import { BarChart3, Bell, CheckCircle2, Eye, EyeOff, FolderKanban } from 'lucide-react'
import { useState, type FormEvent, type ReactNode } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { ApiError } from '../../api/client'
import { Button } from '../../components/ui/Button'
import { TextField } from '../../components/ui/FormField'
import { DEMO_MODE } from '../../config/app'
import { BrandMark } from '../../layouts/BrandMark'
import { SessionRestoring } from '../../routes/guards'
import { useAuth } from './AuthContext'
import { validateLogin, type LoginFormErrors, type LoginFormValues } from './validation'

export function LoginPage() {
  const { state, login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const from = (location.state as { from?: string } | null)?.from ?? '/dashboard'

  const [values, setValues] = useState<LoginFormValues>({ email: '', password: '' })
  const [errors, setErrors] = useState<LoginFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [showPassword, setShowPassword] = useState(false)

  if (state.status === 'loading') return <SessionRestoring />
  if (state.status === 'authenticated') return <Navigate to={from} replace />

  const update = (field: keyof LoginFormValues) => (value: string) => {
    setValues((v) => ({ ...v, [field]: value }))
    if (errors[field]) setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const onSubmit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const validation = validateLogin(values)
    setErrors(validation)
    if (Object.keys(validation).length > 0) return

    setSubmitting(true)
    try {
      await login(values.email.trim(), values.password)
      navigate(from, { replace: true })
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

  return (
    <div className="flex min-h-full items-stretch bg-page p-3 sm:p-4">
      <div className="mx-auto grid w-full max-w-6xl overflow-hidden rounded-card border border-line bg-surface lg:grid-cols-2">
        {/* Sign-in form */}
        <main className="flex flex-col justify-center px-6 py-10 sm:px-12">
          <BrandMark />
          <h1 className="mt-10 text-2xl font-semibold tracking-tight">Sign in to your account</h1>
          <p className="mt-1 text-sm text-ink-muted">Use the email and password provided by your administrator.</p>

          {DEMO_MODE && (
            <p role="note" className="mt-6 rounded-lg border border-warning/50 bg-warning/10 px-3 py-2 text-xs text-ink">
              <strong>Demo mode:</strong> sign in with <code>admin@demo.local</code>, <code>pm@demo.local</code> or{' '}
              <code>employee@demo.local</code> and password <code>Demo@12345</code>.
            </p>
          )}

          <form noValidate onSubmit={onSubmit} className="mt-8 flex flex-col gap-5" aria-describedby={formError ? 'login-error' : undefined}>
            {formError && (
              <div id="login-error" role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
                {formError}
              </div>
            )}

            <TextField
              label="Email"
              type="email"
              name="email"
              autoComplete="username"
              required
              value={values.email}
              onChange={(e) => update('email')(e.target.value)}
              error={errors.email}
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
                className="pr-10"
              />
              <button
                type="button"
                onClick={() => setShowPassword((v) => !v)}
                aria-label={showPassword ? 'Hide password' : 'Show password'}
                aria-pressed={showPassword}
                className="absolute top-[30px] right-1 flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:text-ink"
              >
                {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>

            <Button type="submit" loading={submitting} className="mt-2 w-full">
              Sign in
            </Button>
          </form>
        </main>

        {/* Product introduction panel */}
        <aside className="hidden flex-col justify-between bg-gradient-to-br from-brand-500 to-brand-700 p-12 text-white lg:flex">
          <BrandMark inverted />
          <div>
            <h2 className="text-3xl leading-tight font-semibold">Plan projects, assign work and see progress in one place.</h2>
            <ul className="mt-8 flex flex-col gap-4 text-sm text-white/90">
              <Feature icon={<FolderKanban className="h-5 w-5" />} text="Projects with clear owners and team membership" />
              <Feature icon={<CheckCircle2 className="h-5 w-5" />} text="Tasks with priorities, due dates and a simple status workflow" />
              <Feature icon={<BarChart3 className="h-5 w-5" />} text="Dashboards for progress, overdue work and team workload" />
              <Feature icon={<Bell className="h-5 w-5" />} text="Notifications when work is assigned or updated" />
            </ul>
          </div>
          <p className="text-xs text-white/70">Access is based on your role. Contact an administrator for an account.</p>
        </aside>
      </div>
    </div>
  )
}

function Feature({ icon, text }: { icon: ReactNode; text: string }) {
  return (
    <li className="flex items-center gap-3">
      <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-white/15" aria-hidden="true">
        {icon}
      </span>
      {text}
    </li>
  )
}
