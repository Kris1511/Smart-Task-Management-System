import { useMutation } from '@tanstack/react-query'
import { ShieldCheck } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { disableTwoFactor, enableTwoFactor, requestTwoFactorCode, resendTwoFactorCode } from '../../api/auth'
import { ApiError } from '../../api/client'
import type { TwoFactorChallenge, User } from '../../api/types'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { Dialog } from '../../components/ui/Dialog'
import { TextField } from '../../components/ui/FormField'
import { useAuth } from '../auth/AuthContext'
import { TwoFactorCodeForm } from '../auth/TwoFactorCodeForm'

/** Turns signing in with a code on, after a first code has shown that the emails arrive, or off with the password. */
export function TwoFactorCard({ user, onDone }: { user: User; onDone: (notice: string) => void }) {
  const { updateUser } = useAuth()
  const [challenge, setChallenge] = useState<TwoFactorChallenge | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [turningOff, setTurningOff] = useState(false)
  const start = useMutation({
    mutationFn: requestTwoFactorCode,
    onMutate: () => setMessage(null),
    onSuccess: setChallenge,
    onError: (error) =>
      setMessage(
        error instanceof ApiError && error.code === 'EMAIL_NOT_SET_UP'
          ? 'This needs emails, and TaskFlow cannot send any yet. Please ask your administrator to set them up.'
          : error.message,
      ),
  })
  const on = user.twoFactorEnabled

  return (
    <Card aria-labelledby="two-factor">
      <CardHeader
        titleId="two-factor"
        title={
          <span className="flex items-center gap-2">
            <ShieldCheck className="h-4 w-4 text-ink-muted" aria-hidden="true" />
            Two-factor sign-in
          </span>
        }
        subtitle="Signing in then needs your password and a code sent to your email. A stolen password alone is not enough."
        actions={<Badge className={on ? 'border-good/30 bg-good/5' : undefined}>{on ? 'On' : 'Off'}</Badge>}
      />
      {message && (
        <p role="alert" className="mb-3 text-sm text-critical-ink">
          {message}
        </p>
      )}
      {on ? (
        <Button variant="secondary" onClick={() => setTurningOff(true)}>
          Turn off
        </Button>
      ) : challenge ? (
        <>
          <p className="mb-4 text-sm text-ink">
            We sent a 6-digit code to <span className="font-medium break-words">{user.email}</span>. Enter it to turn on two-factor sign-in.
          </p>
          <TwoFactorCodeForm
            challenge={challenge}
            submitLabel="Turn on"
            cancelLabel="Cancel"
            onSubmit={async (code) => {
              updateUser(await enableTwoFactor(challenge.challenge, code))
              setChallenge(null)
              onDone('Two-factor sign-in is on. From now on, you get a code by email when you sign in.')
            }}
            onResend={() => resendTwoFactorCode(challenge.challenge)}
            onExpired={(reason) => {
              setChallenge(null)
              setMessage(reason)
            }}
            onCancel={() => setChallenge(null)}
          />
        </>
      ) : (
        <Button onClick={() => start.mutate()} loading={start.isPending}>
          Turn on
        </Button>
      )}
      {turningOff && (
        <TurnOffDialog
          onClose={() => setTurningOff(false)}
          onDone={(updated) => {
            setTurningOff(false)
            updateUser(updated)
            onDone('Two-factor sign-in is off. Your password is enough to sign in.')
          }}
        />
      )}
    </Card>
  )
}

function TurnOffDialog({ onClose, onDone }: { onClose: () => void; onDone: (user: User) => void }) {
  const [password, setPassword] = useState('')
  const [missing, setMissing] = useState(false)
  const turnOff = useMutation({ mutationFn: (value: string) => disableTwoFactor(value), onSuccess: onDone })
  const fieldError = turnOff.error instanceof ApiError ? turnOff.error.fieldErrors.password : undefined

  const submit = (event: FormEvent) => {
    event.preventDefault()
    setMissing(!password)
    if (password) turnOff.mutate(password)
  }

  return (
    <Dialog open onClose={onClose} title="Turn off two-factor sign-in?" description="Whoever knows your password can then sign in.">
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {turnOff.isError && !fieldError && (
          <p role="alert" className="text-sm text-critical-ink">
            {turnOff.error.message}
          </p>
        )}
        <TextField
          label="Your password"
          type="password"
          required
          autoComplete="current-password"
          value={password}
          error={missing ? 'Enter your password.' : fieldError}
          onChange={(e) => {
            setPassword(e.target.value)
            setMissing(false)
          }}
        />
        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose} disabled={turnOff.isPending}>
            Cancel
          </Button>
          <Button type="submit" variant="danger" loading={turnOff.isPending}>
            Turn off
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
