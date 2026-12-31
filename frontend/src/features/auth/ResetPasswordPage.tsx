import { useMutation } from '@tanstack/react-query'
import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { choosePassword } from '../../api/auth'
import { ApiError } from '../../api/client'
import { Button } from '../../components/ui/Button'
import { TextField } from '../../components/ui/FormField'
import { useAuth } from './AuthContext'
import type { LoginPageState } from './LoginPage'
import { FormAlert, SignInLayout } from './SignInLayout'
import { passwordError } from './validation'

/** Opened by the link in the email: `/reset-password#token=…`. What follows the # never reaches a server or its log. */
export function ResetPasswordPage() {
  const { logout } = useAuth()
  const navigate = useNavigate()
  const { hash } = useLocation()
  const [token] = useState(() => new URLSearchParams(hash.slice(1)).get('token') ?? '')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [errors, setErrors] = useState<{ password?: string; confirm?: string }>({})

  // Out of the address bar and the history, where others could find it.
  useEffect(() => {
    if (hash) void navigate({ hash: '' }, { replace: true })
  }, [hash, navigate])

  const choose = useMutation({
    mutationFn: (newPassword: string) => choosePassword(token, newPassword),
    onSuccess: async () => {
      // Every session of the account has ended, perhaps one in this browser too.
      await logout()
      const state: LoginPageState = { notice: 'Your new password is set. Please sign in with it.' }
      navigate('/login', { replace: true, state })
    },
    onError: (error) => {
      if (error instanceof ApiError) setErrors({ password: error.fieldErrors.password })
    },
  })

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const found = { password: passwordError(password), confirm: confirm === password ? undefined : 'Passwords do not match.' }
    setErrors(found)
    if (!found.password && !found.confirm) choose.mutate(password)
  }

  const invalidLink = choose.error instanceof ApiError && choose.error.code === 'INVALID_RESET_LINK'
  if (!token || invalidLink) {
    return (
      <SignInLayout
        title="This link does not work"
        description={token ? 'Links work once and for 30 minutes only.' : 'The link is incomplete, or this page was loaded again. Open the link from the email once more.'}
      >
        <div className="mt-8 flex animate-rise flex-col gap-5">
          <p role="alert" className="sr-only">
            This link does not work.
          </p>
          <Link
            to="/forgot-password"
            className="inline-flex h-12 items-center justify-center rounded-full bg-brand-500 px-5 text-sm font-medium text-on-brand transition duration-200 hover:bg-brand-600"
          >
            Ask for a new link
          </Link>
          <Link to="/login" className="self-center text-sm font-medium text-brand-600 hover:underline">
            Back to sign-in
          </Link>
        </div>
      </SignInLayout>
    )
  }

  const formError = !choose.isError
    ? null
    : !(choose.error instanceof ApiError)
      ? 'Something went wrong. Please try again.'
      : choose.error.fieldErrors.password
        ? null
        : choose.error.message

  return (
    <SignInLayout title="Choose a new password" description="You will be signed out everywhere and then sign in with the new password.">
      <form noValidate onSubmit={submit} className="mt-8 flex animate-rise flex-col gap-5">
        <FormAlert message={formError} />
        <TextField
          label="New password"
          type="password"
          name="newPassword"
          autoComplete="new-password"
          required
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          error={errors.password}
          hint="8–64 characters, mixing letters with numbers or symbols."
          className="h-12"
        />
        <TextField
          label="Confirm new password"
          type="password"
          name="confirmPassword"
          autoComplete="new-password"
          required
          value={confirm}
          onChange={(e) => setConfirm(e.target.value)}
          error={errors.confirm}
          className="h-12"
        />
        <Button type="submit" loading={choose.isPending} className="mt-2 h-12 w-full">
          Set the new password
        </Button>
      </form>
    </SignInLayout>
  )
}
