import { useEffect, useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import type { TwoFactorChallenge } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { TextField } from '../../components/ui/FormField'
import { cn } from '../../utils/cn'
import { FormAlert } from './SignInLayout'

/** Entering a code from an email, or asking for another one. */
export function TwoFactorCodeForm({
  challenge,
  submitLabel,
  cancelLabel,
  onSubmit,
  onResend,
  onExpired,
  onCancel,
  className,
}: {
  challenge: TwoFactorChallenge
  submitLabel: string
  cancelLabel: string
  onSubmit: (code: string) => Promise<void>
  onResend: () => Promise<TwoFactorChallenge>
  /** No code helps any more; the person has to start again. */
  onExpired: (message: string) => void
  onCancel: () => void
  className?: string
}) {
  const [code, setCode] = useState('')
  const [codeError, setCodeError] = useState<string | undefined>()
  const [formError, setFormError] = useState<string | null>(null)
  const [sentAgain, setSentAgain] = useState(false)
  const [busy, setBusy] = useState<'submit' | 'resend' | null>(null)
  const [resendsLeft, setResendsLeft] = useState(challenge.resendsLeft)
  const [wait, setWait] = useCountdown(challenge.resendIn)

  const run = async (what: 'submit' | 'resend', work: () => Promise<void>) => {
    setCodeError(undefined)
    setFormError(null)
    setSentAgain(false)
    setBusy(what)
    try {
      await work()
    } catch (error) {
      if (!(error instanceof ApiError)) setFormError('Something went wrong. Please try again.')
      else if (error.code === 'CODE_EXPIRED') return onExpired(error.message)
      else if (error.fieldErrors.code) setCodeError(error.fieldErrors.code)
      else setFormError(error.message)
    }
    setBusy(null)
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (code.length !== 6) {
      setCodeError('Enter the 6 digits from the email.')
      return
    }
    void run('submit', () => onSubmit(code))
  }

  const resend = () =>
    run('resend', async () => {
      const next = await onResend()
      setResendsLeft(next.resendsLeft)
      setWait(next.resendIn)
      setCode('')
      setSentAgain(true)
    })

  return (
    <form noValidate onSubmit={submit} className={cn('flex flex-col gap-5', className)}>
      <FormAlert message={formError} />
      <TextField
        label="Code"
        name="code"
        required
        autoFocus
        inputMode="numeric"
        autoComplete="one-time-code"
        value={code}
        // A pasted code may have a space in the middle.
        onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
        error={codeError}
        hint={`Valid for ${Math.round(challenge.expiresIn / 60)} minutes. If it does not come, look in your spam folder.`}
        className="h-12 text-lg! tracking-[0.4em] tabular-nums"
      />
      <p role="status" className="sr-only">
        {sentAgain ? 'A new code was sent.' : ''}
      </p>
      <Button type="submit" loading={busy === 'submit'} disabled={busy !== null} className="h-12 w-full">
        {submitLabel}
      </Button>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Button variant="ghost" size="sm" onClick={onCancel} disabled={busy !== null}>
          {cancelLabel}
        </Button>
        {resendsLeft > 0 && (
          <Button variant="ghost" size="sm" onClick={() => void resend()} loading={busy === 'resend'} disabled={busy !== null || wait > 0}>
            {wait > 0 ? `Send another code in ${wait} s` : 'Send another code'}
          </Button>
        )}
      </div>
    </form>
  )
}

/** Seconds that are left. Counts by the clock, because browsers slow down timers in the background. */
function useCountdown(seconds: number): [number, (seconds: number) => void] {
  const [end, setEnd] = useState(() => Date.now() + seconds * 1000)
  const [now, setNow] = useState(() => Date.now())
  const left = Math.max(0, Math.ceil((end - now) / 1000))
  const running = left > 0

  useEffect(() => {
    if (!running) return
    const timer = setInterval(() => setNow(Date.now()), 500)
    return () => clearInterval(timer)
  }, [running])

  const restart = (next: number) => {
    setNow(Date.now())
    setEnd(Date.now() + next * 1000)
  }
  return [left, restart]
}
