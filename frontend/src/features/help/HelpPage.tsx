import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { Card, CardHeader } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'

const link = 'font-medium text-brand-600 hover:underline'

interface Topic {
  title: string
  items: { q: string; a: ReactNode }[]
}

const TOPICS: Topic[] = [
  {
    title: 'Projects and tasks',
    items: [
      {
        q: 'Who can create projects?',
        a: 'Administrators and Project Managers. Employees can view the projects they are members of.',
      },
      {
        q: 'Why can’t I see a project?',
        a: 'Only project members and administrators can view a project. Ask the project’s manager to add you.',
      },
      {
        q: 'What do the task statuses mean?',
        a: 'To do → In progress → In review → Done. Use Blocked when work cannot continue until something else is resolved.',
      },
      {
        q: 'Which timezone are due dates shown in?',
        a: 'Due dates are stored in UTC and shown in your device’s local timezone. A task becomes overdue once its due day is over where you are.',
      },
      {
        q: 'How do I see tasks by due date?',
        a: (
          <>
            Open the <Link to="/calendar" className={link}>Calendar</Link> and switch between month, week and day. Choose the first day of
            the week in <Link to="/settings" className={link}>Settings</Link>.
          </>
        ),
      },
    ],
  },
  {
    title: 'Team and reporting',
    items: [
      {
        q: 'What do the workload levels mean?',
        a: 'They count a person’s open tasks in your projects. Light: 0–1 open. Balanced: 2–5. High load: 6–9 open, or any overdue task. Overloaded: 10 or more open, or 3 or more overdue.',
      },
      {
        q: 'What is the difference between Analytics and Reports?',
        a: 'Analytics shows trends for everyone: tasks created and completed over a period, status, priority, project progress and workload. Reports, for Administrators and Project Managers, adds downloadable project and task summaries.',
      },
      {
        q: 'How do I open a report download?',
        a: 'Reports download as CSV files that open in Excel, Google Sheets or LibreOffice. Text that a spreadsheet could run as a formula (starting with =, +, - or @) is saved with a leading apostrophe so it stays plain text.',
      },
    ],
  },
  {
    title: 'Your account',
    items: [
      {
        q: 'How do I change my password?',
        a: (
          <>
            On <Link to="/profile" className={link}>My profile</Link>, enter your current password and the new one. You stay signed in here;
            every other device is signed out.
          </>
        ),
      },
      {
        q: 'I forgot my password.',
        a: 'Contact your administrator to reset it.',
      },
      {
        q: 'Can I turn off notifications?',
        a: (
          <>
            Yes, in <Link to="/settings" className={link}>Settings</Link> you can switch off status changes, task updates, comments and
            due-date reminders. Notifications about tasks assigned to you or taken off you are always delivered.
          </>
        ),
      },
    ],
  },
]

export function HelpPage() {
  return (
    <div>
      <PageHeader title="Help & Support" description="Answers to common questions. For anything else, contact your administrator." />
      <div className="flex flex-col gap-4">
        {TOPICS.map((topic, index) => (
          <Card key={topic.title} aria-labelledby={`help-topic-${index}`}>
            <CardHeader titleId={`help-topic-${index}`} title={topic.title} />
            <dl className="divide-y divide-line">
              {topic.items.map((item) => (
                <div key={item.q} className="py-4 first:pt-0 last:pb-0">
                  <dt className="font-medium text-ink">{item.q}</dt>
                  <dd className="mt-1 text-sm text-ink-muted">{item.a}</dd>
                </div>
              ))}
            </dl>
          </Card>
        ))}
      </div>
    </div>
  )
}
