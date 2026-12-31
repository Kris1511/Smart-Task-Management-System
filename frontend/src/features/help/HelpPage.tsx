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
        a: 'To do → In progress → In review → Done. Use Blocked when work cannot continue until something else is resolved. A blocked task must be unblocked before it can be done, and a finished one reopened before it can be blocked.',
      },
      {
        q: 'How do I move a task on the board?',
        a: 'Drag its card to another column, or choose the status in the menu on the card. You can move tasks assigned to you; Administrators and the project’s managers can move all of them.',
      },
      {
        q: 'Why can’t I set a task to Done?',
        a: 'It probably waits for another task. The task’s page lists what must be done first, under Dependencies. The project’s managers can complete it anyway; its history then says so.',
      },
      {
        q: 'How do I set up a task that comes back every week?',
        a: (
          <>
            Administrators and Project Managers create it under <Link to="/tasks/recurring" className={link}>Recurring</Link>. Each task
            appears at the start of the day it is due, or up to 30 days earlier. Changing the rule does not change tasks that already exist.
          </>
        ),
      },
      {
        q: 'How do I tell a colleague about something in a comment?',
        a: 'Write @ and choose the name. The colleague gets a notification that leads to the task. You can mention the members of the task’s project.',
      },
      {
        q: 'Can I change or delete a comment?',
        a: 'You can change and delete your own comments. The project’s managers can delete every comment. A changed comment is marked as edited, and everyone in the project can read its earlier texts. A deleted comment cannot be read any more.',
      },
      {
        q: 'Which files can I add to a task or project?',
        a: 'PDF, Word, Excel, PNG and JPG files up to 10 MB each, at most 50 per task or project. Everyone in the project can open them. The person who uploaded a file and the project’s managers can replace or delete it. Files are not checked for viruses.',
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
    title: 'Recording time',
    items: [
      {
        q: 'How do I record time?',
        a: (
          <>
            On the page of a task, start the timer or add time by hand. You can record time on tasks assigned to you, and in projects you
            manage on every task. One timer runs at a time; it stays in the top bar until you stop it. Your week is under{' '}
            <Link to="/tasks/time" className={link}>My time</Link>.
          </>
        ),
      },
      {
        q: 'Who sees the time I record?',
        a: 'Everyone in the project sees a task’s total. Your single entries are visible to you, the project’s managers and administrators.',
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
        q: 'How do I move work from one person to another?',
        a: (
          <>
            Under <Link to="/team/workload" className={link}>Workload</Link>, the managers of a project choose “Move tasks” next to a
            person, then the tasks and who gets them. Both people are notified.
          </>
        ),
      },
      {
        q: 'What is the difference between Analytics and Reports?',
        a: 'Analytics shows trends for everyone: tasks created and completed over a period, how much was on time, status, priority, project progress and workload. Reports, for Administrators and Project Managers, adds what each person completed, the recorded time and files to download.',
      },
      {
        q: 'What do “on time” and “at risk” mean?',
        a: 'A task is on time if it was completed by its due date; tasks without a due date do not count either way. An active project is at risk if it has overdue tasks or its end date has passed.',
      },
      {
        q: 'How do I open a report download?',
        a: 'Choose Excel to sort, filter and calculate (it also opens in Google Sheets and LibreOffice), or PDF to read, print and send. A PDF holds up to 5,000 rows and an Excel file up to 50,000. The two CSV files are for other programs; text in them that a spreadsheet could run as a formula gets a leading apostrophe, so it stays plain text.',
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
        a: 'Choose “Forgot your password?” on the sign-in page. You get an email with a link that works once, for 30 minutes. If your organization has not set up emails, your administrator can set a new password for you.',
      },
      {
        q: 'How do I protect my account better?',
        a: (
          <>
            Under <Link to="/profile/security" className={link}>Security</Link>, turn on two-factor sign-in. Signing in then also needs a code
            sent to your email. If you cannot get your emails any more, your administrator can turn it off.
          </>
        ),
      },
      {
        q: 'Somebody else may have used my account. What can I do?',
        a: (
          <>
            <Link to="/profile" className={link}>Change your password</Link>: that signs out every other device at once. Under{' '}
            <Link to="/profile/security" className={link}>Security</Link> you see where you are signed in and every attempt to sign in.
          </>
        ),
      },
      {
        q: 'Can I turn off notifications?',
        a: (
          <>
            Yes, in <Link to="/settings" className={link}>Settings</Link> you can switch off changes to tasks, comments, mentions and
            reminders about due dates. You always hear of tasks assigned to you or taken off you, and of your place in projects.
          </>
        ),
      },
      {
        q: 'When do I get an email?',
        a: (
          <>
            If your organization has set up emails: when you get a task or join a project, before a task is due and when it is overdue. An
            email that you no longer need, because you have read the notification, is not sent. You can switch off each kind in{' '}
            <Link to="/settings" className={link}>Settings</Link>.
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
