import type { Role } from "@/features/auth/AuthContext";

export type NavItem = { href: string; label: string; testId: string; roles?: Role[] };

/** Main navigation; items with `roles` are only shown to those roles. */
export const NAV_ITEMS: NavItem[] = [
  { href: "/dashboard", label: "Dashboard", testId: "nav-dashboard" },
  { href: "/tasks", label: "Tasks", testId: "nav-tasks" },
  { href: "/issues", label: "Issues", testId: "nav-issues" },
  { href: "/feedback", label: "Feedback", testId: "nav-feedback" },
  { href: "/notes", label: "Notes", testId: "nav-notes" },
  { href: "/reports", label: "Reports", testId: "nav-reports", roles: ["MANAGER", "ADMIN"] },
  { href: "/users", label: "Users", testId: "nav-users", roles: ["MANAGER", "ADMIN"] },
  { href: "/profile", label: "Profile", testId: "nav-profile" },
];

export function navItemsFor(role: Role) {
  return NAV_ITEMS.filter((item) => !item.roles || item.roles.includes(role));
}

export function isActive(pathname: string, href: string) {
  return pathname === href || pathname.startsWith(`${href}/`);
}
