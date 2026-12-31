import { useState } from 'react'
import { Link } from 'react-router'
import { listSignIns } from '../../api/auth'
import { Card, CardHeader } from '../../components/ui/Card'
import { SuccessNotice } from '../../components/ui/ListControls'
import { PageHeader } from '../../components/ui/PageHeader'
import { useAuth } from '../auth/AuthContext'
import { ProfileTabs } from './ProfileTabs'
import { SessionsCard } from './SessionsCard'
import { SignInHistory } from './SignInHistory'
import { TwoFactorCard } from './TwoFactorCard'

/** How safe your account is: two-factor sign-in, where you are signed in, and who tried to sign in. */
export function SecurityPage() {
  const { state } = useAuth()
  const [notice, setNotice] = useState<string | null>(null)
  if (state.status !== 'authenticated') return null

  return (
    <div>
      <PageHeader title="Security" description="Protect your account, and see where it is used." />
      <ProfileTabs />
      <SuccessNotice message={notice} onDismiss={() => setNotice(null)} />
      <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
        <div className="flex flex-col gap-4">
          <TwoFactorCard user={state.user} onDone={setNotice} />
          <SessionsCard onDone={setNotice} />
        </div>
        <Card className="self-start" aria-labelledby="sign-in-history">
          <CardHeader
            titleId="sign-in-history"
            title="Sign-in history"
            subtitle={
              <>
                Kept for a limited time. If there is something you do not recognise, <Link to="/profile" className="text-brand-600 hover:underline">change your password</Link>.
              </>
            }
          />
          <SignInHistory queryKey={['account', 'sign-ins']} load={listSignIns} />
        </Card>
      </div>
    </div>
  )
}
