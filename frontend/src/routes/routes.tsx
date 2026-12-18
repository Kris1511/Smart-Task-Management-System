import { Navigate, type RouteObject } from 'react-router'
import { UsersPage } from '../features/admin/UsersPage'
import { AnalyticsPage } from '../features/analytics/AnalyticsPage'
import { LoginPage } from '../features/auth/LoginPage'
import { CalendarPage } from '../features/calendar/CalendarPage'
import { LazyDashboardPage } from '../features/dashboard/LazyDashboardPage'
import { HelpPage } from '../features/help/HelpPage'
import { NotificationsPage } from '../features/notifications/NotificationsPage'
import { ProfilePage } from '../features/profile/ProfilePage'
import { ProjectDetailPage } from '../features/projects/ProjectDetailPage'
import { ProjectsPage } from '../features/projects/ProjectsPage'
import { ReportsPage } from '../features/reports/ReportsPage'
import { SettingsPage } from '../features/settings/SettingsPage'
import { LazyTaskDetailPage, LazyTasksPage } from '../features/tasks/LazyTaskPages'
import { TeamPage } from '../features/team/TeamPage'
import { AppLayout } from '../layouts/AppLayout'
import { NotFoundPage } from './ErrorPages'
import { RequireAuth, RequireRole } from './guards'

/** Route table (SRS §4 "Suggested React routes" plus the navigation screens). */
export const routes: RouteObject[] = [
  { path: '/login', element: <LoginPage /> },
  {
    element: <RequireAuth />,
    children: [
      {
        element: <AppLayout />,
        children: [
          { index: true, element: <Navigate to="/dashboard" replace /> },
          { path: 'dashboard', element: <LazyDashboardPage /> },
          { path: 'tasks', element: <LazyTasksPage /> },
          { path: 'tasks/my', element: <LazyTasksPage mine /> },
          { path: 'tasks/:taskId', element: <LazyTaskDetailPage /> },
          { path: 'projects', element: <ProjectsPage /> },
          { path: 'projects/:projectId', element: <ProjectDetailPage /> },
          { path: 'analytics', element: <AnalyticsPage /> },
          { path: 'calendar', element: <CalendarPage /> },
          { path: 'team', element: <TeamPage /> },
          { path: 'reports', element: <ReportsPage /> },
          { path: 'notifications', element: <NotificationsPage /> },
          { path: 'profile', element: <ProfilePage /> },
          { path: 'settings', element: <SettingsPage /> },
          { path: 'help', element: <HelpPage /> },
          {
            path: 'admin',
            element: <RequireRole roles={['ADMIN']} />,
            children: [{ path: 'users', element: <UsersPage /> }],
          },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
]
