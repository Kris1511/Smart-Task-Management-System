import { Tabs } from '../../components/ui/Tabs'

const TABS = [
  { to: '/tasks', label: 'All tasks', end: true },
  { to: '/tasks/my', label: 'My tasks' },
  { to: '/tasks/recurring', label: 'Recurring' },
  { to: '/tasks/time', label: 'My time' },
]

/** Switches between the task screens. */
export const TaskTabs = () => <Tabs label="Task lists" tabs={TABS} />
