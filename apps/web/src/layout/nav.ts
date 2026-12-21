import type { Role } from '@onboarding-diary/shared';
import {
  CircleUserRound,
  FileText,
  LayoutDashboard,
  ListChecks,
  type LucideIcon,
  MessageSquare,
  NotebookPen,
  TriangleAlert,
  UserCog,
  Users,
} from 'lucide-react';

export interface NavItem {
  to: string;
  label: string;
  /** Shorter label for the mobile tab bar. */
  tabLabel?: string;
  icon: LucideIcon;
  roles: readonly Role[];
}

const ALL: readonly Role[] = ['RECRUIT', 'MANAGER', 'ADMIN'];

export const NAV_ITEMS: readonly NavItem[] = [
  { to: '/dashboard', label: 'Dashboard', tabLabel: 'Home', icon: LayoutDashboard, roles: ALL },
  { to: '/tasks', label: 'Tasks', icon: ListChecks, roles: ['RECRUIT'] },
  { to: '/issues', label: 'Issues', icon: TriangleAlert, roles: ['RECRUIT'] },
  { to: '/feedback', label: 'Feedback', icon: MessageSquare, roles: ['RECRUIT'] },
  { to: '/notes', label: 'Notes', icon: NotebookPen, roles: ['RECRUIT'] },
  { to: '/recruits', label: 'Recruits', icon: Users, roles: ['MANAGER', 'ADMIN'] },
  { to: '/reports', label: 'Reports', icon: FileText, roles: ALL },
  { to: '/admin/users', label: 'Users', icon: UserCog, roles: ['ADMIN'] },
  { to: '/profile', label: 'Profile', icon: CircleUserRound, roles: ALL },
];

/** Tabs shown on phones (< 640 px); everything else is under "More". */
const TAB_PATHS: Record<Role, readonly string[]> = {
  RECRUIT: ['/dashboard', '/tasks', '/issues', '/feedback'],
  MANAGER: ['/dashboard', '/recruits', '/reports'],
  ADMIN: ['/dashboard', '/recruits', '/reports', '/admin/users'],
};

export function navItemsFor(role: Role): NavItem[] {
  return NAV_ITEMS.filter((item) => item.roles.includes(role));
}

export function tabItemsFor(role: Role): NavItem[] {
  return TAB_PATHS[role].map((path) => NAV_ITEMS.find((item) => item.to === path)!);
}
