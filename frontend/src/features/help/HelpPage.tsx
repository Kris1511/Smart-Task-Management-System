import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'

const FAQ = [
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
    a: 'Due dates are stored in UTC and shown in your device’s local timezone.',
  },
  {
    q: 'I forgot my password.',
    a: 'Contact your administrator to reset it.',
  },
]

export function HelpPage() {
  return (
    <div>
      <PageHeader title="Help & Support" description="Answers to common questions." />
      <Card>
        <dl className="divide-y divide-line">
          {FAQ.map((item) => (
            <div key={item.q} className="py-4 first:pt-0 last:pb-0">
              <dt className="font-medium text-ink">{item.q}</dt>
              <dd className="mt-1 text-sm text-ink-muted">{item.a}</dd>
            </div>
          ))}
        </dl>
      </Card>
    </div>
  )
}
