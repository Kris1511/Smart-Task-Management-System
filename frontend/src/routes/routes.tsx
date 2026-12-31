import { Navigate, type RouteObject } from 'react-router'
import { ForgotPasswordPage } from '../features/auth/ForgotPasswordPage'
import { LoginPage } from '../features/auth/LoginPage'
import { ResetPasswordPage } from '../features/auth/ResetPasswordPage'
import { HelpPage } from '../features/help/HelpPage'
import { ProfilePage } from '../features/profile/ProfilePage'
import { SettingsPage } from '../features/settings/SettingsPage'
import { AppLayout } from '../layouts/AppLayout'
import { NotFoundPage, RouteErrorPage } from './ErrorPages'
import { RequireAuth, RequireRole } from './guards'
import { lazyPage } from './lazyPage'

// Loaded on first visit (see lazyPage). Smaller pages are bundled with the app shell.
const DashboardPage = lazyPage(() => import('../features/dashboard/DashboardPage').then((m) => m.DashboardPage), 'Loading dashboard…')
const TasksPage = lazyPage(() => import('../features/tasks/TasksPage').then((m) => m.TasksPage), 'Loading tasks…')
const TaskDetailPage = lazyPage(() => import('../features/tasks/TaskDetailPage').then((m) => m.TaskDetailPage), 'Loading task…')
const RecurringTasksPage = lazyPage(
  () => import('../features/recurring/RecurringTasksPage').then((m) => m.RecurringTasksPage),
  'Loading recurring tasks…',
)
const MyTimePage = lazyPage(() => import('../features/time/MyTimePage').then((m) => m.MyTimePage), 'Loading your time…')
const ProjectsPage = lazyPage(() => import('../features/projects/ProjectsPage').then((m) => m.ProjectsPage), 'Loading projects…')
const ProjectDetailPage = lazyPage(
  () => import('../features/projects/ProjectDetailPage').then((m) => m.ProjectDetailPage),
  'Loading project…',
)
const NotificationsPage = lazyPage(
  () => import('../features/notifications/NotificationsPage').then((m) => m.NotificationsPage),
  'Loading notifications…',
)
const AnalyticsPage = lazyPage(() => import('../features/analytics/AnalyticsPage').then((m) => m.AnalyticsPage), 'Loading analytics…')
const CalendarPage = lazyPage(() => import('../features/calendar/CalendarPage').then((m) => m.CalendarPage), 'Loading the calendar…')
const TeamPage = lazyPage(() => import('../features/team/TeamPage').then((m) => m.TeamPage), 'Loading team members…')
const WorkloadPage = lazyPage(() => import('../features/team/WorkloadPage').then((m) => m.WorkloadPage), 'Loading the workload…')
const ReportsPage = lazyPage(() => import('../features/reports/ReportsPage').then((m) => m.ReportsPage), 'Loading reports…')
const SecurityPage = lazyPage(() => import('../features/profile/SecurityPage').then((m) => m.SecurityPage), 'Loading security…')
const UsersPage = lazyPage(() => import('../features/admin/UsersPage').then((m) => m.UsersPage), 'Loading users…')
const AuditPage = lazyPage(() => import('../features/admin/AuditPage').then((m) => m.AuditPage), 'Loading the audit log…')
const SystemPage = lazyPage(() => import('../features/admin/SystemPage').then((m) => m.SystemPage), 'Loading the system status…')

const pages: RouteObject[] = [
  { index: true, element: <Navigate to="/dashboard" replace /> },
  { path: 'dashboard', element: <DashboardPage /> },
  { path: 'tasks', element: <TasksPage /> },
  { path: 'tasks/my', element: <TasksPage mine /> },
  { path: 'tasks/recurring', element: <RecurringTasksPage /> },
  { path: 'tasks/time', element: <MyTimePage /> },
  { path: 'tasks/:taskId', element: <TaskDetailPage /> },
  { path: 'projects', element: <ProjectsPage /> },
  { path: 'projects/:projectId', element: <ProjectDetailPage /> },
  { path: 'analytics', element: <AnalyticsPage /> },
  { path: 'calendar', element: <CalendarPage /> },
  { path: 'team', element: <TeamPage /> },
  { path: 'team/workload', element: <WorkloadPage /> },
  {
    path: 'reports',
    element: <RequireRole roles={['ADMIN', 'PROJECT_MANAGER']} />,
    children: [{ index: true, element: <ReportsPage /> }],
  },
  { path: 'notifications', element: <NotificationsPage /> },
  { path: 'profile', element: <ProfilePage /> },
  { path: 'profile/security', element: <SecurityPage /> },
  { path: 'settings', element: <SettingsPage /> },
  { path: 'help', element: <HelpPage /> },
  {
    path: 'admin',
    element: <RequireRole roles={['ADMIN']} />,
    children: [
      { path: 'users', element: <UsersPage /> },
      { path: 'audit', element: <AuditPage /> },
      { path: 'system', element: <SystemPage /> },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
]

/** Route table (SRS §4 "Suggested React routes" plus the navigation screens). */
export const routes: RouteObject[] = [
  {
    errorElement: <RouteErrorPage standalone />,
    children: [
      { path: '/login', element: <LoginPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/reset-password', element: <ResetPasswordPage /> },
      {
        element: <RequireAuth />,
        children: [
          {
            element: <AppLayout />,
            // A page that fails leaves the menu usable.
            children: [{ errorElement: <RouteErrorPage />, children: pages }],
          },
        ],
      },
    ],
  },
]
