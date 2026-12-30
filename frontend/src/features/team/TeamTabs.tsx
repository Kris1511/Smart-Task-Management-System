import { Tabs } from '../../components/ui/Tabs'

const TABS = [
  { to: '/team', label: 'Members', end: true },
  { to: '/team/workload', label: 'Workload' },
]

/** Switches between the team screens. */
export const TeamTabs = () => <Tabs label="Team screens" tabs={TABS} />
