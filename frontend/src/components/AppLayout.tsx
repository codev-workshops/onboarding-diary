import React, { useEffect, useState } from 'react';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  Alert,
  AppBar,
  Badge,
  Box,
  Divider,
  Drawer,
  IconButton,
  List,
  ListItemButton,
  ListItemIcon,
  ListItemText,
  Toolbar,
  Typography,
  Button,
} from '@mui/material';
import MenuIcon from '@mui/icons-material/Menu';
import DashboardIcon from '@mui/icons-material/Dashboard';
import ChecklistIcon from '@mui/icons-material/Checklist';
import BugReportIcon from '@mui/icons-material/BugReport';
import FeedbackIcon from '@mui/icons-material/RateReview';
import NotesIcon from '@mui/icons-material/Description';
import AssessmentIcon from '@mui/icons-material/Assessment';
import FactCheckIcon from '@mui/icons-material/FactCheck';
import PeopleIcon from '@mui/icons-material/People';
import NotificationsIcon from '@mui/icons-material/Notifications';
import ApartmentIcon from '@mui/icons-material/Apartment';
import CategoryIcon from '@mui/icons-material/Category';
import AccountCircleIcon from '@mui/icons-material/AccountCircle';
import LogoutIcon from '@mui/icons-material/Logout';
import { useAuth } from '../auth/AuthContext';
import { StatusChip } from './StatusChip';
import { apiClient } from '../api/client';
import {
  countUnacknowledgedNotifications,
  NOTIFICATIONS_CHANGED_EVENT,
} from '../api/notificationsApi';

const BADGE_REFRESH_MS = 60_000;

/** Unacknowledged Admin notification count for the nav badge; refreshes on navigation, focus, changes and every minute. */
function useUnacknowledgedCount(enabled: boolean, routeKey: string): number {
  const [count, setCount] = useState(0);
  useEffect(() => {
    if (!enabled) {
      setCount(0);
      return undefined;
    }
    let cancelled = false;
    const refresh = () => {
      countUnacknowledgedNotifications()
        .then((n) => {
          if (!cancelled) setCount(n);
        })
        .catch(() => {
          // The badge is advisory; keep the last known count on errors.
        });
    };
    refresh();
    const timer = window.setInterval(refresh, BADGE_REFRESH_MS);
    const onVisible = () => {
      if (document.visibilityState === 'visible') refresh();
    };
    window.addEventListener(NOTIFICATIONS_CHANGED_EVENT, refresh);
    window.addEventListener('focus', refresh);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
      window.removeEventListener(NOTIFICATIONS_CHANGED_EVENT, refresh);
      window.removeEventListener('focus', refresh);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [enabled, routeKey]);
  return count;
}

const DRAWER_WIDTH = 240;

interface NavItem {
  label: string;
  path: string;
  icon: React.ReactNode;
  badge?: number;
}

export function AppLayout() {
  const { user, clearSession } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [recoveryNotice, setRecoveryNotice] = useState<number | null>(
    () => (location.state as { recoveryCodesRemaining?: number } | null)?.recoveryCodesRemaining ?? null,
  );
  const [mobileOpen, setMobileOpen] = useState(false);
  const unacknowledged = useUnacknowledgedCount(user?.role === 'ADMIN', location.pathname);

  const navItems: NavItem[] = [];
  if (user && user.role !== 'PENDING' && user.role !== 'EMAIL_VERIFICATION') {
    navItems.push(
      { label: 'Dashboard', path: '/dashboard', icon: <DashboardIcon fontSize="small" /> },
      { label: 'Task Log', path: '/tasks', icon: <ChecklistIcon fontSize="small" /> },
      { label: 'Issue Log', path: '/issues', icon: <BugReportIcon fontSize="small" /> },
      { label: 'Feedback', path: '/feedback', icon: <FeedbackIcon fontSize="small" /> },
      { label: 'Additional Notes', path: '/notes', icon: <NotesIcon fontSize="small" /> },
      { label: 'Reports', path: '/reports', icon: <AssessmentIcon fontSize="small" /> },
    );
    if (user.role === 'MANAGER' || user.role === 'ADMIN') {
      navItems.push({
        label: 'Checklists',
        path: '/checklists',
        icon: <FactCheckIcon fontSize="small" />,
      });
    }
    if (user.role === 'ADMIN') {
      navItems.push(
        {
          label: 'Manage Users',
          path: '/admin/users',
          icon: <PeopleIcon fontSize="small" />,
        },
        { label: 'Departments', path: '/admin/departments', icon: <ApartmentIcon fontSize="small" /> },
        { label: 'Task Categories', path: '/admin/task-categories', icon: <CategoryIcon fontSize="small" /> },
        {
          label: 'Notifications',
          path: '/admin/notifications',
          icon: <NotificationsIcon fontSize="small" />,
          badge: unacknowledged,
        },
      );
    }
  }
  navItems.push({
    label: 'Account',
    path: '/account',
    icon: <AccountCircleIcon fontSize="small" />,
  });

  const handleSignOut = async () => {
    try {
      await apiClient.post('/api/auth/logout');
    } catch {
      // Clear local session regardless of network error
    } finally {
      clearSession();
      navigate('/login');
    }
  };

  const drawerContent = (
    <Box sx={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      <Toolbar sx={{ px: 2, minHeight: 56 }}>
        <Typography variant="h6" color="primary" sx={{ fontWeight: 700, letterSpacing: '-0.02em' }}>
          Onboarding Diary
        </Typography>
      </Toolbar>
      <Divider />
      <List sx={{ px: 1, py: 1.5, flexGrow: 1 }}>
        {navItems.map((item) => {
          const selected =
            location.pathname === item.path || location.pathname.startsWith(`${item.path}/`);
          return (
            <ListItemButton
              key={item.path}
              selected={selected}
              onClick={() => {
                navigate(item.path);
                setMobileOpen(false);
              }}
              sx={{
                borderRadius: 1.5,
                mb: 0.5,
                '&.Mui-selected': {
                  bgcolor: 'rgba(79, 70, 229, 0.08)',
                  color: 'primary.main',
                  '& .MuiListItemIcon-root': { color: 'primary.main' },
                },
              }}
            >
              <ListItemIcon sx={{ minWidth: 36 }}>{item.icon}</ListItemIcon>
              <ListItemText
                primary={item.label}
                primaryTypographyProps={{ fontSize: '0.875rem', fontWeight: selected ? 600 : 500 }}
              />
              {item.badge !== undefined && item.badge > 0 && (
                <Badge
                  badgeContent={item.badge}
                  max={99}
                  color="error"
                  aria-label={`${item.badge} unacknowledged`}
                  sx={{ mr: 1.5, '& .MuiBadge-badge': { position: 'static', transform: 'none' } }}
                />
              )}
            </ListItemButton>
          );
        })}
      </List>
    </Box>
  );

  return (
    <Box sx={{ display: 'flex', minHeight: '100vh', bgcolor: 'background.default' }}>
      <AppBar
        position="fixed"
        color="inherit"
        elevation={0}
        sx={{
          width: { md: `calc(100% - ${DRAWER_WIDTH}px)` },
          ml: { md: `${DRAWER_WIDTH}px` },
          borderBottom: '1px solid',
          borderColor: 'divider',
          bgcolor: 'background.paper',
        }}
      >
        <Toolbar sx={{ minHeight: 56, justifyContent: 'space-between' }}>
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
            <IconButton
              aria-label="Open navigation menu"
              edge="start"
              onClick={() => setMobileOpen((prev) => !prev)}
              sx={{ display: { md: 'none' } }}
            >
              <MenuIcon />
            </IconButton>
            <Typography variant="subtitle1" sx={{ fontWeight: 600 }}>
              {navItems.find(
                (n) => location.pathname === n.path || location.pathname.startsWith(`${n.path}/`),
              )?.label ?? 'Onboarding Diary'}
            </Typography>
          </Box>
          {user && (
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
              <Typography variant="body2" color="text.secondary" sx={{ display: { xs: 'none', sm: 'block' } }}>
                {user.name}
              </Typography>
              <StatusChip code={user.role} />
              <Button
                size="small"
                color="inherit"
                startIcon={<LogoutIcon fontSize="small" />}
                onClick={() => void handleSignOut()}
              >
                Sign Out
              </Button>
            </Box>
          )}
        </Toolbar>
      </AppBar>

      <Box component="nav" sx={{ width: { md: DRAWER_WIDTH }, flexShrink: { md: 0 } }}>
        <Drawer
          variant="temporary"
          open={mobileOpen}
          onClose={() => setMobileOpen(false)}
          ModalProps={{ keepMounted: true }}
          sx={{
            display: { xs: 'block', md: 'none' },
            '& .MuiDrawer-paper': { boxSizing: 'border-box', width: DRAWER_WIDTH },
          }}
        >
          {drawerContent}
        </Drawer>
        <Drawer
          variant="permanent"
          open
          sx={{
            display: { xs: 'none', md: 'block' },
            '& .MuiDrawer-paper': { boxSizing: 'border-box', width: DRAWER_WIDTH },
          }}
        >
          {drawerContent}
        </Drawer>
      </Box>

      <Box
        component="main"
        sx={{
          flexGrow: 1,
          p: { xs: 2, md: 3 },
          mt: '56px',
          width: { md: `calc(100% - ${DRAWER_WIDTH}px)` },
          maxWidth: 1440,
        }}
      >
        {recoveryNotice !== null && (
          <Alert
            severity="warning"
            sx={{ mb: 2 }}
            onClose={() => setRecoveryNotice(null)}
            action={
              <Button color="inherit" size="small" onClick={() => { setRecoveryNotice(null); navigate('/account'); }}>
                Go to Account
              </Button>
            }
          >
            You signed in with a recovery code. {recoveryNotice} recovery code{recoveryNotice === 1 ? '' : 's'} left —
            consider changing your device or regenerating your codes.
          </Alert>
        )}
        <Outlet />
      </Box>
    </Box>
  );
}
