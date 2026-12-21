import type { Role } from '@onboarding-diary/shared';
import { Navigate, type RouteObject } from 'react-router-dom';
import { PublicOnly, RequireAuth, RequireRole } from './auth/guards';
import { UserEditPage } from './features/admin/UserEditPage';
import { UserListPage } from './features/admin/UserListPage';
import { FeedbackDetailPage } from './features/feedback/FeedbackDetailPage';
import { FeedbackFormPage } from './features/feedback/FeedbackFormPage';
import { FeedbackListPage } from './features/feedback/FeedbackListPage';
import { IssueDetailPage } from './features/issues/IssueDetailPage';
import { IssueFormPage } from './features/issues/IssueFormPage';
import { IssueListPage } from './features/issues/IssueListPage';
import { NoteDetailPage } from './features/notes/NoteDetailPage';
import { NoteFormPage } from './features/notes/NoteFormPage';
import { NoteListPage } from './features/notes/NoteListPage';
import { RecruitLayout } from './features/recruits/RecruitLayout';
import { RecruitListPage } from './features/recruits/RecruitListPage';
import { TaskDetailPage } from './features/tasks/TaskDetailPage';
import { TaskFormPage } from './features/tasks/TaskFormPage';
import { TaskListPage } from './features/tasks/TaskListPage';
import { AppLayout } from './layout/AppLayout';
import { ComingSoonPage } from './pages/ComingSoonPage';
import { DashboardPage } from './features/dashboard/DashboardPage';
import { ForbiddenPage } from './pages/ForbiddenPage';
import { LoginPage } from './pages/LoginPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { ProfilePage } from './pages/ProfilePage';
import { SignupPage } from './pages/SignupPage';

/** Routes from later build steps; placeholders until then, but already role-guarded. */
function placeholders(roles: Role[], pages: Array<[path: string, title: string]>): RouteObject {
  return {
    element: <RequireRole roles={roles} />,
    children: pages.map(([path, title]) => ({
      path: `${path}/*`,
      element: <ComingSoonPage title={title} />,
    })),
  };
}

export const routes: RouteObject[] = [
  {
    element: <PublicOnly />,
    children: [
      { path: '/login', element: <LoginPage /> },
      { path: '/signup', element: <SignupPage /> },
    ],
  },
  {
    element: <RequireAuth />,
    children: [
      { path: '/', element: <Navigate to="/dashboard" replace /> },
      {
        element: <AppLayout />,
        children: [
          { path: '/dashboard', element: <DashboardPage /> },
          { path: '/profile', element: <ProfilePage /> },
          { path: '/403', element: <ForbiddenPage /> },
          placeholders(['RECRUIT', 'MANAGER', 'ADMIN'], [['/reports', 'Reports']]),
          {
            element: <RequireRole roles={['RECRUIT']} />,
            children: [
              { path: '/tasks', element: <TaskListPage /> },
              { path: '/tasks/new', element: <TaskFormPage /> },
              { path: '/tasks/:id', element: <TaskDetailPage /> },
              { path: '/tasks/:id/edit', element: <TaskFormPage /> },
              { path: '/issues', element: <IssueListPage /> },
              { path: '/issues/new', element: <IssueFormPage /> },
              { path: '/issues/:id', element: <IssueDetailPage /> },
              { path: '/issues/:id/edit', element: <IssueFormPage /> },
              { path: '/feedback', element: <FeedbackListPage /> },
              { path: '/feedback/new', element: <FeedbackFormPage /> },
              { path: '/feedback/:id', element: <FeedbackDetailPage /> },
              { path: '/feedback/:id/edit', element: <FeedbackFormPage /> },
              { path: '/notes', element: <NoteListPage /> },
              { path: '/notes/new', element: <NoteFormPage /> },
              { path: '/notes/:id', element: <NoteDetailPage /> },
              { path: '/notes/:id/edit', element: <NoteFormPage /> },
            ],
          },
          {
            element: <RequireRole roles={['MANAGER', 'ADMIN']} />,
            children: [
              { path: '/recruits', element: <RecruitListPage /> },
              {
                path: '/recruits/:recruitId',
                element: <RecruitLayout />,
                children: [
                  { index: true, element: <Navigate to="tasks" replace /> },
                  { path: 'tasks', element: <TaskListPage /> },
                  { path: 'tasks/:id', element: <TaskDetailPage /> },
                  { path: 'issues', element: <IssueListPage /> },
                  { path: 'issues/:id', element: <IssueDetailPage /> },
                  { path: 'feedback', element: <FeedbackListPage /> },
                  { path: 'feedback/:id', element: <FeedbackDetailPage /> },
                  { path: 'notes', element: <NoteListPage /> },
                  { path: 'notes/:id', element: <NoteDetailPage /> },
                ],
              },
            ],
          },
          {
            element: <RequireRole roles={['ADMIN']} />,
            children: [
              { path: '/admin/users', element: <UserListPage /> },
              { path: '/admin/users/:id', element: <UserEditPage /> },
            ],
          },
        ],
      },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
];
