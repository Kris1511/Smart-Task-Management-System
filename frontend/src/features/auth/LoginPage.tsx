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
    <div className="flex min-h-full items-center p-3 sm:p-6">
      <div className="mx-auto grid w-full max-w-6xl animate-rise gap-5 lg:min-h-[min(44rem,calc(100vh-3rem))] lg:grid-cols-2">
        {/* Sign-in form */}
        <main className="stagger flex flex-col justify-center rounded-card bg-surface px-6 py-12 shadow-card sm:px-12">
          <BrandMark />
          <h1 className="mt-10 animate-rise text-3xl font-semibold tracking-tight">Sign in to your account</h1>
          <p className="mt-2 animate-rise text-sm text-ink-muted">Use the email and password provided by your administrator.</p>

          {DEMO_MODE && (
            <p role="note" className="mt-6 rounded-lg border border-warning/50 bg-warning/10 px-3 py-2 text-xs text-ink">
              <strong>Demo mode:</strong> sign in with <code>admin@demo.local</code>, <code>pm@demo.local</code> or{' '}
              <code>employee@demo.local</code> and password <code>Demo@12345</code>.
            </p>
          )}

          <form noValidate onSubmit={onSubmit} className="mt-8 flex animate-rise flex-col gap-5" aria-describedby={formError ? 'login-error' : undefined}>
            {formError && (
              <div id="login-error" role="alert" className="animate-pop rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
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
          </form>
        </main>

        {/* Product introduction panel */}
        <aside className="tone-dark relative isolate hidden flex-col overflow-hidden rounded-card p-12 shadow-card lg:flex">
          <PanelArt />
          <BrandMark inverted />
          <div className="mt-auto mb-12">
            <h2 className="text-3xl leading-tight font-semibold tracking-tight xl:text-4xl">Plan projects, assign work and see progress in one place.</h2>
            <ul className="stagger mt-8 flex flex-col gap-4 text-sm text-white/90">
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

/** Rings that turn into place and a line that draws itself, behind the text of the dark panel. Decoration, not data. */
function PanelArt() {
  return (
    <div aria-hidden="true" className="absolute inset-0 -z-10">
      <div className="panel-rings absolute -top-10 -right-8 h-56 w-56">
        <Ring radius={104} arc={0.3} color="#6f6f74" seconds={7} />
        <Ring radius={82} arc={0.42} color="#a6a6ab" seconds={5.5} reverse />
        <Ring radius={60} arc={0.24} color="#f2f2f3" seconds={4} />
      </div>
      <svg viewBox="0 0 560 160" preserveAspectRatio="none" fill="none" className="absolute inset-x-0 bottom-1 h-10 w-full">
        <path
          className="line-draw"
          pathLength={1}
          d="M-20 100C60 20 110 120 190 70S310-20 380 50 500 100 580 0"
          stroke="#3d3d41"
          strokeWidth="3"
          strokeLinecap="round"
        />
      </svg>
    </div>
  )
}

/** Each ring is its own picture, so the browser can turn it without redrawing the panel. */
function Ring({ radius, arc, color, seconds, reverse = false }: { radius: number; arc: number; color: string; seconds: number; reverse?: boolean }) {
  return (
    <svg
      viewBox="0 0 224 224"
      fill="none"
      strokeWidth="12"
      className="ring-turn absolute inset-0 h-full w-full"
      style={{ animationDuration: `${seconds}s`, animationDirection: reverse ? 'reverse' : 'normal' }}
    >
      <circle cx="112" cy="112" r={radius} stroke="#2b2b2e" />
      <circle cx="112" cy="112" r={radius} stroke={color} strokeLinecap="round" pathLength={1} strokeDasharray={`${arc} ${1 - arc}`} />
    </svg>
  )
}

function Feature({ icon, text }: { icon: ReactNode; text: string }) {
  return (
    <li className="flex animate-rise items-center gap-3">
      <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-white text-black" aria-hidden="true">
        {icon}
      </span>
      {text}
    </li>
  )
}
