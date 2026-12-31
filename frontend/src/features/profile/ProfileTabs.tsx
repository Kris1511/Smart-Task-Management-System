import { Tabs } from '../../components/ui/Tabs'

const TABS = [
  { to: '/profile', label: 'Profile', end: true },
  { to: '/profile/security', label: 'Security' },
]

/** Switches between the screens about your own account. */
export const ProfileTabs = () => (
  <div className="mb-4 flex">
    <Tabs label="Profile screens" tabs={TABS} />
  </div>
)
