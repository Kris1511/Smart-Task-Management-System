import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { requestPasswordReset } from '../../api/auth'
import { ApiError } from '../../api/client'
import { Button } from '../../components/ui/Button'
import { TextField } from '../../components/ui/FormField'
import { FormAlert, SignInLayout } from './SignInLayout'
import { emailError } from './validation'

const back = (
  <Link to="/login" className="self-center text-sm font-medium text-brand-600 hover:underline">
    Back to sign-in
  </Link>
)

/** Asks for a link to choose a new password. */
export function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const [error, setError] = useState<string | undefined>()
  const request = useMutation({ mutationFn: (address: string) => requestPasswordReset(address) })

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const found = emailError(email)
    setError(found)
    if (!found) request.mutate(email.trim())
  }

  if (request.isSuccess) {
    return (
      <SignInLayout title="Check your email" description="This page does not say whether there is an account, to protect the people who have one.">
        <div className="mt-8 flex animate-rise flex-col gap-5 text-sm text-ink">
          <p role="status">
            If <span className="font-medium break-words">{request.variables}</span> belongs to an account, an email with a link is on its way. The link
            works once, for 30 minutes.
          </p>
          <p className="text-ink-muted">Nothing there after a few minutes? Look in your spam folder, or ask your administrator to set a new password.</p>
          {back}
        </div>
      </SignInLayout>
    )
  }

  return (
    <SignInLayout title="Forgot your password?" description="Enter your email, and we send you a link to choose a new password.">
      <form noValidate onSubmit={submit} className="mt-8 flex animate-rise flex-col gap-5">
        <FormAlert message={request.isError ? messageOf(request.error) : null} />
        <TextField
          label="Email"
          type="email"
          name="email"
          autoComplete="username"
          required
          value={email}
          onChange={(e) => {
            setEmail(e.target.value)
            setError(undefined)
          }}
          error={error}
          className="h-12"
          placeholder="you@company.com"
        />
        <Button type="submit" loading={request.isPending} className="mt-2 h-12 w-full">
          Send the link
        </Button>
        {back}
      </form>
    </SignInLayout>
  )
}

function messageOf(error: Error): string {
  if (!(error instanceof ApiError)) return 'Something went wrong. Please try again.'
  if (error.code === 'EMAIL_NOT_SET_UP') return 'TaskFlow cannot send emails yet. Please ask your administrator to set a new password for you.'
  return error.message
}
