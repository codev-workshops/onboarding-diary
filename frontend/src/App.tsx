import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Box, CircularProgress, CssBaseline, ThemeProvider } from '@mui/material';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { appTheme } from './theme/theme';
import { AuthProvider, useAuth } from './auth/AuthContext';
import { RequireAuth, RequireRole } from './auth/RouteGuards';
import { landingPathFor } from './auth/loginChallenge';
import { AppLayout } from './components/AppLayout';
import { LoginPage } from './features/auth/LoginPage';
import { ForcedEnrollmentPage } from './features/auth/ForcedEnrollmentPage';
import { SignupPage } from './features/auth/SignupPage';
import { ForcedPasswordChangePage } from './features/auth/ForcedPasswordChangePage';
import { ForgotPasswordPage } from './features/auth/ForgotPasswordPage';
import { ResetPasswordPage } from './features/auth/ResetPasswordPage';
import { VerifyEmailPage } from './features/auth/VerifyEmailPage';
import { UserAccountDetailPage } from './features/admin/UserAccountDetailPage';
import { AccountPage } from './features/account/AccountPage';
import { ManageUsersPage } from './features/admin/ManageUsersPage';
import { NotificationsPage } from './features/admin/NotificationsPage';
import { DepartmentsPage } from './features/admin/DepartmentsPage';
import { TaskCategoriesPage } from './features/admin/TaskCategoriesPage';
import { TaskLogPage } from './features/tasks/TaskLogPage';
import { TaskDetailPage } from './features/tasks/TaskDetailPage';
import { IssueLogPage } from './features/issues/IssueLogPage';
import { IssueDetailPage } from './features/issues/IssueDetailPage';
import { FeedbackPage } from './features/feedback/FeedbackPage';
import { FeedbackDetailPage } from './features/feedback/FeedbackDetailPage';
import { AdditionalNotesPage } from './features/notes/AdditionalNotesPage';
import { NoteDetailPage } from './features/notes/NoteDetailPage';
import { DashboardPage } from './features/dashboard/DashboardPage';
import { CategoryBreakdownPage } from './features/dashboard/CategoryBreakdownPage';
import { ReportsPage } from './features/reports/ReportsPage';
import { RecruitProgressSummaryPage } from './features/reports/RecruitProgressSummaryPage';
import { SearchPage } from './features/search/SearchPage';
import { ChecklistsListPage } from './features/checklists/ChecklistsListPage';
import { ChecklistDetailPage } from './features/checklists/ChecklistDetailPage';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: false,
      refetchOnWindowFocus: false,
    },
  },
});


function HomeRedirect() {
  const { user, isLoading } = useAuth();
  if (isLoading) {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', minHeight: '100vh' }}>
        <CircularProgress />
      </Box>
    );
  }
  if (!user) {
    return <Navigate to="/login" replace />;
  }
  return <Navigate to={landingPathFor(user.role)} replace />;
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/signup" element={<SignupPage />} />
      <Route path="/login/enroll" element={<ForcedEnrollmentPage />} />
      <Route path="/login/change-password" element={<ForcedPasswordChangePage />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />
      <Route path="/verify-email" element={<VerifyEmailPage />} />

      <Route element={<RequireAuth />}>
        <Route element={<AppLayout />}>
          <Route path="/account" element={<AccountPage />} />

          <Route element={<RequireRole allowedRoles={['RECRUIT', 'MANAGER', 'ADMIN']} />}>
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/dashboard/categories" element={<CategoryBreakdownPage />} />
            <Route path="/search" element={<SearchPage />} />
            <Route path="/tasks" element={<TaskLogPage />} />
            <Route path="/tasks/board" element={<TaskLogPage />} />
            <Route path="/tasks/:id" element={<TaskDetailPage />} />
            <Route path="/issues" element={<IssueLogPage />} />
            <Route path="/issues/:id" element={<IssueDetailPage />} />
            <Route path="/feedback" element={<FeedbackPage />} />
            <Route path="/feedback/:id" element={<FeedbackDetailPage />} />
            <Route path="/notes" element={<AdditionalNotesPage />} />
            <Route path="/notes/:id" element={<NoteDetailPage />} />
            <Route path="/reports" element={<ReportsPage />} />
            <Route path="/reports/progress/:recruitId" element={<RecruitProgressSummaryPage />} />
          </Route>

          <Route element={<RequireRole allowedRoles={['MANAGER', 'ADMIN']} />}>
            <Route path="/checklists" element={<ChecklistsListPage />} />
            <Route path="/checklists/new" element={<ChecklistDetailPage />} />
            <Route path="/checklists/:id" element={<ChecklistDetailPage />} />
          </Route>

          <Route element={<RequireRole allowedRoles={['ADMIN']} />}>
            <Route path="/admin/users" element={<ManageUsersPage />} />
            <Route path="/admin/users/:id" element={<UserAccountDetailPage />} />
            <Route path="/admin/departments" element={<DepartmentsPage />} />
            <Route path="/admin/task-categories" element={<TaskCategoriesPage />} />
            <Route path="/admin/notifications" element={<NotificationsPage />} />
          </Route>
        </Route>
      </Route>

      <Route path="/" element={<HomeRedirect />} />
      <Route path="*" element={<HomeRedirect />} />
    </Routes>
  );
}

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider theme={appTheme}>
        <CssBaseline />
        <BrowserRouter>
          <AuthProvider>
            <AppRoutes />
          </AuthProvider>
        </BrowserRouter>
      </ThemeProvider>
    </QueryClientProvider>
  );
}

export default App;
