import { BrowserRouter, Link, Route, Routes } from 'react-router-dom'
import { AuthProvider } from './auth/AuthContext'
import { ProtectedRoute } from './auth/ProtectedRoute'
import { Layout } from './components/Layout'
import { ToastProvider } from './components/Toast'
import { ViewingProvider } from './components/Viewing'
import { AdminUsersPage } from './pages/AdminUsersPage'
import { LoginPage, RegisterPage } from './pages/AuthPages'
import { DashboardPage } from './pages/DashboardPage'
import { EntryPage } from './pages/EntryPage'
import { feedbackConfig, issuesConfig, notesConfig, tasksConfig } from './pages/entryConfigs'
import { ProfilePage } from './pages/ProfilePage'
import { ReportsPage } from './pages/ReportsPage'

function NotFound() {
  return (
    <div className="p-8 text-center">
      <h1 className="text-20 font-bold text-heading">Page not found</h1>
      <Link to="/" className="mt-2 inline-block text-14 text-link hover:underline">Back to dashboard</Link>
    </div>
  )
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route element={<ProtectedRoute><ViewingProvider><Layout /></ViewingProvider></ProtectedRoute>}>
        <Route index element={<DashboardPage />} />
        <Route path="tasks" element={<EntryPage key="tasks" config={tasksConfig} />} />
        <Route path="issues" element={<EntryPage key="issues" config={issuesConfig} />} />
        <Route path="feedback" element={<EntryPage key="feedback" config={feedbackConfig} />} />
        <Route path="notes" element={<EntryPage key="notes" config={notesConfig} />} />
        <Route path="reports" element={<ReportsPage />} />
        <Route path="profile" element={<ProfilePage />} />
        <Route path="admin/users" element={<ProtectedRoute roles={['Admin']}><AdminUsersPage /></ProtectedRoute>} />
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <ToastProvider>
          <AppRoutes />
        </ToastProvider>
      </AuthProvider>
    </BrowserRouter>
  )
}
