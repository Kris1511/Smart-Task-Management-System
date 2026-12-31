/**
 * DEMO DATA ONLY — fictional people and numbers for `npm run dev:demo`.
 * Never imported by production code paths; delete once Phases 3–6 provide real APIs.
 */
import type { DashboardSummary, User } from '../api/types'

export const DEMO_PASSWORD = 'Demo@12345'

const CREATED = '2026-01-05T09:00:00Z'

function demoUser(id: number, fullName: string, email: string, role: User['role'], jobTitle: string | null): User {
  return { id, fullName, email, role, jobTitle, active: true, twoFactorEnabled: false, createdAt: CREATED, updatedAt: CREATED }
}

export const DEMO_USERS: User[] = [
  demoUser(1, 'Asha Demo-Admin', 'admin@demo.local', 'ADMIN', 'Operations lead'),
  demoUser(2, 'Ravi Demo-Manager', 'pm@demo.local', 'PROJECT_MANAGER', 'Project manager'),
  demoUser(3, 'Nila Demo-Employee', 'employee@demo.local', 'EMPLOYEE', 'Frontend developer'),
]

/** Small deterministic PRNG so the demo looks the same on every load. */
function seeded(seed: number) {
  let s = seed
  return () => {
    s = (s * 1664525 + 1013904223) % 4294967296
    return s / 4294967296
  }
}

function isoDate(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

export function buildDemoDashboard(now = new Date()): DashboardSummary {
  const rand = seeded(42)
  const to = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  const from = new Date(to)
  from.setDate(to.getDate() - 6)

  const cells: DashboardSummary['teamActivity']['cells'] = []
  for (let d = new Date(from); d <= to; d.setDate(d.getDate() + 1)) {
    const weekend = d.getDay() === 0 || d.getDay() === 6
    for (let hour = 8; hour <= 17; hour++) {
      const base = weekend ? 1 : 6
      const count = Math.max(0, Math.round(rand() * base * (hour === 12 ? 0.4 : 1)))
      cells.push({ date: isoDate(d), hour, count })
    }
  }
  const totalEvents = cells.reduce((s, c) => s + c.count, 0)

  return {
    generatedAt: now.toISOString(),
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
    kpis: { activeProjects: 12, utilizationRate: 0.78, averageCompletionDays: 3.2, atRiskProjects: 2 },
    overdueTasks: 9,
    statusDistribution: [
      { status: 'TODO', count: 34 },
      { status: 'IN_PROGRESS', count: 41 },
      { status: 'IN_REVIEW', count: 12 },
      { status: 'DONE', count: 58 },
      { status: 'BLOCKED', count: 5 },
    ],
    priorityDistribution: [
      { priority: 'URGENT', count: 6 },
      { priority: 'HIGH', count: 27 },
      { priority: 'MEDIUM', count: 39 },
      { priority: 'LOW', count: 20 },
    ],
    teamActivity: {
      from: isoDate(from),
      to: isoDate(to),
      totalEvents,
      changeVsPreviousPeriod: 0.08,
      cells,
    },
    teamWorkload: [
      { userId: 11, fullName: 'Demo Person A', jobTitle: 'Product Manager', active: true, activeTasks: 12, overdueTasks: 1, status: 'BALANCED' },
      { userId: 12, fullName: 'Demo Person B', jobTitle: 'UX Researcher', active: true, activeTasks: 6, overdueTasks: 0, status: 'LIGHT' },
      { userId: 13, fullName: 'Demo Person C', jobTitle: 'Frontend Developer', active: true, activeTasks: 15, overdueTasks: 4, status: 'HIGH' },
      { userId: 14, fullName: 'Demo Person D', jobTitle: 'Backend Developer', active: true, activeTasks: 19, overdueTasks: 6, status: 'OVERLOADED' },
      { userId: 15, fullName: 'Demo Person E', jobTitle: 'QA Specialist', active: true, activeTasks: 10, overdueTasks: 1, status: 'BALANCED' },
    ],
  }
}
