import { Bell, CalendarDays, LifeBuoy, LogOut, ShieldCheck, UserRound } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import type { NotificationType } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { SelectField } from '../../components/ui/FormField'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, LoadingState } from '../../components/ui/States'
import { setWeekStart, useWeekStart, type WeekStart } from '../../utils/devicePreferences'
import { useAuth } from '../auth/AuthContext'
import { useNotificationPreferences, useUpdateNotificationPreferences } from '../notifications/queries'

const NOTIFICATION_TEXT: Record<NotificationType, { label: string; description: string }> = {
  TASK_ASSIGNED: { label: 'Assigned to a task', description: 'Someone gives you a task.' },
  TASK_UNASSIGNED: { label: 'Removed from a task', description: 'A task you had is given to someone else or unassigned.' },
  TASK_STATUS_CHANGED: { label: 'Status changes', description: 'A task you are assigned to or reported moves to another status.' },
  TASK_UPDATED: { label: 'Task edits', description: 'The details, priority or due date of your task change.' },
  TASK_COMMENTED: { label: 'Comments', description: 'Someone comments on a task you are assigned to or reported.' },
  TASK_DUE_SOON: { label: 'Due soon', description: 'A task assigned to you is due within 24 hours.' },
}

function SectionTitle({ icon, children }: { icon: ReactNode; children: ReactNode }) {
  return (
    <span className="flex items-center gap-2">
      <span aria-hidden="true" className="text-ink-muted">
        {icon}
      </span>
      {children}
    </span>
  )
}

export function SettingsPage() {
  const { hasRole, logout } = useAuth()
  return (
    <div>
      <PageHeader title="Settings" description="Your preferences. Profile details and password are on My profile." />
      <div className="grid gap-4 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <NotificationSettings />
        <div className="flex flex-col gap-4">
          <CalendarSettings />
          {hasRole('ADMIN') && (
            <Card>
              <CardHeader
                title={<SectionTitle icon={<ShieldCheck className="h-4 w-4" />}>Administration</SectionTitle>}
                subtitle="Organization-level settings."
              />
              <Link to="/admin/users" className="text-sm font-medium text-brand-600 hover:underline">
                User management — create accounts, change roles, activate or deactivate
              </Link>
            </Card>
          )}
          <Card>
            <CardHeader title={<SectionTitle icon={<UserRound className="h-4 w-4" />}>Account</SectionTitle>} />
            <ul className="flex flex-col gap-3 text-sm">
              <li>
                <Link to="/profile" className="font-medium text-brand-600 hover:underline">
                  My profile and password
                </Link>
              </li>
              <li>
                <Link to="/help" className="inline-flex items-center gap-1.5 font-medium text-brand-600 hover:underline">
                  <LifeBuoy className="h-4 w-4" aria-hidden="true" />
                  Help &amp; Support
                </Link>
              </li>
              <li>
                <Button variant="secondary" size="sm" icon={<LogOut className="h-4 w-4" />} onClick={() => void logout()}>
                  Log out
                </Button>
              </li>
            </ul>
          </Card>
        </div>
      </div>
    </div>
  )
}

function NotificationSettings() {
  const preferences = useNotificationPreferences()
  const update = useUpdateNotificationPreferences()

  return (
    <Card className="self-start">
      <CardHeader
        title={<SectionTitle icon={<Bell className="h-4 w-4" />}>Notifications</SectionTitle>}
        subtitle="Choose what appears in your notifications. Saved to your account."
      />
      {preferences.isPending ? (
        <LoadingState label="Loading notification settings…" />
      ) : preferences.isError ? (
        <ErrorState
          title="We couldn't load your notification settings"
          message={preferences.error instanceof ApiError ? preferences.error.message : 'Please try again.'}
          onRetry={() => void preferences.refetch()}
        />
      ) : (
        <>
          <fieldset aria-busy={update.isPending || undefined}>
            <legend className="sr-only">Notification types</legend>
            <ul className="divide-y divide-line">
              {preferences.data.map((p) => {
                const text = NOTIFICATION_TEXT[p.type]
                const id = `pref-${p.type}`
                return (
                  <li key={p.type} className="flex items-start gap-3 py-3">
                    <input
                      id={id}
                      type="checkbox"
                      checked={p.enabled}
                      disabled={!p.optional}
                      aria-describedby={`${id}-desc`}
                      onChange={(e) => update.mutate([{ type: p.type, enabled: e.target.checked }])}
                      className="mt-0.5 h-4 w-4 shrink-0 accent-brand-500"
                    />
                    <div className="min-w-0">
                      <label htmlFor={id} className="text-sm font-medium text-ink">
                        {text?.label ?? p.type}
                        {!p.optional && <span className="ml-2 text-xs font-normal text-ink-muted">Always on</span>}
                      </label>
                      <p id={`${id}-desc`} className="text-xs text-ink-muted">
                        {text?.description}
                      </p>
                    </div>
                  </li>
                )
              })}
            </ul>
          </fieldset>
          <p role="status" className="mt-2 min-h-5 text-xs text-ink-muted">
            {update.isPending ? 'Saving…' : update.isSuccess ? 'Saved.' : ''}
          </p>
          {update.isError && (
            <p role="alert" className="text-sm text-critical-ink">
              {update.error instanceof ApiError ? update.error.message : 'Could not save. Please try again.'}
            </p>
          )}
        </>
      )}
    </Card>
  )
}

function CalendarSettings() {
  const weekStart = useWeekStart()
  return (
    <Card>
      <CardHeader
        title={<SectionTitle icon={<CalendarDays className="h-4 w-4" />}>Calendar</SectionTitle>}
        subtitle="Saved on this device."
      />
      <SelectField
        label="Week starts on"
        value={String(weekStart)}
        onChange={(e) => setWeekStart(Number(e.target.value) as WeekStart)}
      >
        <option value="1">Monday</option>
        <option value="0">Sunday</option>
      </SelectField>
    </Card>
  )
}
