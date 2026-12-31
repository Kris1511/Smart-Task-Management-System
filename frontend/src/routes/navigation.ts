import {
  Activity,
  BarChart3,
  CalendarDays,
  FileText,
  FolderKanban,
  LayoutDashboard,
  LifeBuoy,
  ListChecks,
  ScrollText,
  Settings,
  ShieldCheck,
  Users,
  type LucideIcon,
} from 'lucide-react'
import type { Role } from '../api/types'

export interface NavItem {
  label: string
  to: string
  icon: LucideIcon
  /** Roles that see this entry. Omit for every authenticated user. UI only — the backend enforces access. */
  roles?: Role[]
}

export const MAIN_NAV: NavItem[] = [
  { label: 'Dashboard', to: '/dashboard', icon: LayoutDashboard },
  { label: 'Tasks', to: '/tasks', icon: ListChecks },
  { label: 'Projects', to: '/projects', icon: FolderKanban },
  { label: 'Analytics', to: '/analytics', icon: BarChart3 },
  { label: 'Calendar', to: '/calendar', icon: CalendarDays },
  { label: 'Team Members', to: '/team', icon: Users },
  { label: 'Reports', to: '/reports', icon: FileText, roles: ['ADMIN', 'PROJECT_MANAGER'] },
  { label: 'User Management', to: '/admin/users', icon: ShieldCheck, roles: ['ADMIN'] },
  { label: 'Audit Log', to: '/admin/audit', icon: ScrollText, roles: ['ADMIN'] },
  { label: 'System Status', to: '/admin/system', icon: Activity, roles: ['ADMIN'] },
]

export const GENERAL_NAV: NavItem[] = [
  { label: 'Settings', to: '/settings', icon: Settings },
  { label: 'Help & Support', to: '/help', icon: LifeBuoy },
]

export function visibleFor(items: NavItem[], role: Role | undefined): NavItem[] {
  return items.filter((item) => !item.roles || (role !== undefined && item.roles.includes(role)))
}
