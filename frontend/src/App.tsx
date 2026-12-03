import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Box, CircularProgress, CssBaseline, ThemeProvider, Typography, Paper } from '@mui/material';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { appTheme } from './theme/theme';
import { AuthProvider, useAuth } from './auth/AuthContext';
import { RequireAuth, RequireRole } from './auth/RouteGuards';
import { AppLayout } from './components/AppLayout';
import { LoginPage } from './features/auth/LoginPage';
import { SignupPage } from './features/auth/SignupPage';
import { AccountPage } from './features/account/AccountPage';
import { ManageUsersPage } from './features/admin/ManageUsersPage';
import { TaskLogPage } from './features/tasks/TaskLogPage';
import { TaskDetailPage } from './features/tasks/TaskDetailPage';
import { IssueLogPage } from './features/issues/IssueLogPage';
import { IssueDetailPage } from './features/issues/IssueDetailPage';
import { FeedbackPage } from './features/feedback/FeedbackPage';
import { FeedbackDetailPage } from './features/feedback/FeedbackDetailPage';
import { AdditionalNotesPage } from './features/notes/AdditionalNotesPage';
import { NoteDetailPage } from './features/notes/NoteDetailPage';
import { DashboardPage } from './features/dashboard/DashboardPage';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: false,
      refetchOnWindowFocus: false,
    },
  },
});

function PlaceholderPage({ title }: { title: string }) {
  return (
    <Paper sx={{ p: 3 }}>
      <Typography variant="h5" gutterBottom>
        {title}
      </Typography>
      <Typography variant="body2" color="text.secondary">
        This module will be implemented in its scheduled milestone.
      </Typography>
    </Paper>
  );
}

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
  return <Navigate to={user.role === 'PENDING' ? '/account' : '/dashboard'} replace />;
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/signup" element={<SignupPage />} />

      <Route element={<RequireAuth />}>
        <Route element={<AppLayout />}>
          <Route path="/account" element={<AccountPage />} />

          <Route element={<RequireRole allowedRoles={['RECRUIT', 'MANAGER', 'ADMIN']} />}>
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/tasks" element={<TaskLogPage />} />
            <Route path="/tasks/:id" element={<TaskDetailPage />} />
            <Route path="/issues" element={<IssueLogPage />} />
            <Route path="/issues/:id" element={<IssueDetailPage />} />
            <Route path="/feedback" element={<FeedbackPage />} />
            <Route path="/feedback/:id" element={<FeedbackDetailPage />} />
            <Route path="/notes" element={<AdditionalNotesPage />} />
            <Route path="/notes/:id" element={<NoteDetailPage />} />
            <Route path="/reports" element={<PlaceholderPage title="Reports" />} />
          </Route>

          <Route element={<RequireRole allowedRoles={['ADMIN']} />}>
            <Route path="/admin/users" element={<ManageUsersPage />} />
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
