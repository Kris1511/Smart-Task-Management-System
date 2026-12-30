import { useId, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from 'react'
import { cn } from '../../utils/cn'

const CONTROL =
  'w-full rounded-lg border bg-surface px-3.5 text-sm text-ink placeholder:text-ink-subtle transition focus:outline-none focus:border-brand-500 focus:ring-3 focus:ring-brand-500/15 disabled:bg-page disabled:text-ink-subtle'

interface FieldShellProps {
  label: string
  error?: string
  hint?: ReactNode
  required?: boolean
  children: (ids: { id: string; describedBy: string | undefined; invalid: boolean }) => ReactNode
}

/** Label + control + hint + field-level error, wired with aria attributes. */
function FieldShell({ label, error, hint, required, children }: FieldShellProps) {
  const id = useId()
  const hintId = hint ? `${id}-hint` : undefined
  const errorId = error ? `${id}-error` : undefined
  const describedBy = [hintId, errorId].filter(Boolean).join(' ') || undefined

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium text-ink">
        {label}
        {required && (
          <span className="ml-0.5 text-critical" aria-hidden="true">
            *
          </span>
        )}
      </label>
      {children({ id, describedBy, invalid: Boolean(error) })}
      {hint && !error && (
        <p id={hintId} className="text-xs text-ink-muted">
          {hint}
        </p>
      )}
      {error && (
        <p id={errorId} className="text-xs font-medium text-critical-ink">
          {error}
        </p>
      )}
    </div>
  )
}

type CommonProps = { label: string; error?: string; hint?: ReactNode }

export function TextField({ label, error, hint, className, required, ...rest }: CommonProps & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <FieldShell label={label} error={error} hint={hint} required={required}>
      {({ id, describedBy, invalid }) => (
        <input
          id={id}
          required={required}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
          className={cn(CONTROL, 'h-10', invalid ? 'border-critical' : 'border-line', className)}
          {...rest}
        />
      )}
    </FieldShell>
  )
}

export function SelectField({
  label,
  error,
  hint,
  className,
  required,
  children,
  ...rest
}: CommonProps & SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <FieldShell label={label} error={error} hint={hint} required={required}>
      {({ id, describedBy, invalid }) => (
        <select
          id={id}
          required={required}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
          className={cn(CONTROL, 'h-10', invalid ? 'border-critical' : 'border-line', className)}
          {...rest}
        >
          {children}
        </select>
      )}
    </FieldShell>
  )
}

export function TextAreaField({
  label,
  error,
  hint,
  className,
  required,
  ...rest
}: CommonProps & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return (
    <FieldShell label={label} error={error} hint={hint} required={required}>
      {({ id, describedBy, invalid }) => (
        <textarea
          id={id}
          required={required}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
          className={cn(CONTROL, 'min-h-24 py-2', invalid ? 'border-critical' : 'border-line', className)}
          {...rest}
        />
      )}
    </FieldShell>
  )
}
