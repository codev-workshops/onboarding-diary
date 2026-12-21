import { ROLE_LABELS } from '@onboarding-diary/shared';
import { BookOpen, Ellipsis, LogOut, Menu, X } from 'lucide-react';
import { type MouseEvent, useCallback, useEffect, useRef, useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import { toast } from 'sonner';
import { useAuth, useCurrentUser } from '../auth/auth-context';
import { Button } from '../components/ui/Button';
import { cn } from '../lib/cn';
import { confirmDiscardUnsavedChanges } from '../lib/use-unsaved-changes';
import { type NavItem, navItemsFor, tabItemsFor } from './nav';

const MAIN_ID = 'main-content';

function Brand() {
  return (
    <span className="flex items-center gap-2 font-semibold text-slate-900">
      <BookOpen aria-hidden="true" className="size-5 text-indigo-600" />
      Onboarding Diary
    </span>
  );
}

function NavList({ items, onNavigate }: { items: NavItem[]; onNavigate?: () => void }) {
  return (
    <ul className="flex flex-col gap-1">
      {items.map(({ to, label, icon: Icon }) => (
        <li key={to}>
          <NavLink
            to={to}
            onClick={onNavigate}
            className={({ isActive }) =>
              cn(
                'flex min-h-11 items-center gap-3 rounded-lg px-3 text-sm font-medium',
                isActive
                  ? 'bg-indigo-50 text-indigo-700'
                  : 'text-slate-700 hover:bg-slate-100 hover:text-slate-900',
              )
            }
          >
            <Icon aria-hidden="true" className="size-5" />
            {label}
          </NavLink>
        </li>
      ))}
    </ul>
  );
}

function UserSummary() {
  const user = useCurrentUser();
  const { logout } = useAuth();
  const [isLoggingOut, setIsLoggingOut] = useState(false);

  const onLogout = async () => {
    if (!confirmDiscardUnsavedChanges()) return;
    setIsLoggingOut(true);
    try {
      await logout();
    } catch {
      setIsLoggingOut(false);
      toast.error("Couldn't log out. Check your connection and try again.");
    }
  };

  return (
    <div className="flex flex-col gap-3 border-t border-slate-200 pt-4">
      <div className="min-w-0 px-3">
        <p className="truncate text-sm font-medium text-slate-900">{user.name}</p>
        <p className="truncate text-xs text-slate-500">
          {ROLE_LABELS[user.role]} · {user.email}
        </p>
      </div>
      <Button variant="ghost" className="justify-start" onClick={onLogout} isLoading={isLoggingOut}>
        {!isLoggingOut && <LogOut aria-hidden="true" className="size-5" />}
        Log out
      </Button>
    </div>
  );
}

/** Slide-in navigation for tablets (hamburger) and phones ("More"). */
function NavDrawer({ items, onClose }: { items: NavItem[]; onClose: () => void }) {
  const closeRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null;
    closeRef.current?.focus();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      opener?.focus();
    };
  }, [onClose]);

  return (
    <div className="fixed inset-0 z-40 lg:hidden">
      <div aria-hidden="true" className="absolute inset-0 bg-slate-900/40" onClick={onClose} />
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Navigation"
        className="absolute inset-y-0 left-0 flex w-72 max-w-[85vw] flex-col gap-4 bg-white p-4 shadow-xl"
      >
        <div className="flex items-center justify-between">
          <Brand />
          <Button ref={closeRef} variant="ghost" aria-label="Close menu" onClick={onClose}>
            <X aria-hidden="true" className="size-5" />
          </Button>
        </div>
        <nav aria-label="Main" className="flex-1 overflow-y-auto">
          <NavList items={items} onNavigate={onClose} />
        </nav>
        <UserSummary />
      </div>
    </div>
  );
}

function BottomTabs({ items, onMore }: { items: NavItem[]; onMore: () => void }) {
  const tabClass = 'flex min-h-14 flex-1 flex-col items-center justify-center gap-0.5 text-xs';
  return (
    <nav
      aria-label="Tabs"
      className="fixed inset-x-0 bottom-0 z-30 flex border-t border-slate-200 bg-white pb-[env(safe-area-inset-bottom)] sm:hidden"
    >
      {items.map(({ to, label, tabLabel, icon: Icon }) => (
        <NavLink
          key={to}
          to={to}
          className={({ isActive }) =>
            cn(tabClass, isActive ? 'font-medium text-indigo-700' : 'text-slate-600')
          }
        >
          <Icon aria-hidden="true" className="size-5" />
          {tabLabel ?? label}
        </NavLink>
      ))}
      <button type="button" onClick={onMore} className={cn(tabClass, 'text-slate-600')}>
        <Ellipsis aria-hidden="true" className="size-5" />
        More
      </button>
    </nav>
  );
}

/**
 * ≥ 1024 px: fixed sidebar. 640–1023 px: top bar with a hamburger drawer.
 * < 640 px: top bar plus bottom tab bar, with the drawer behind "More".
 */
export function AppLayout() {
  const user = useCurrentUser();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const items = navItemsFor(user.role);
  const closeDrawer = useCallback(() => setDrawerOpen(false), []);

  const skipToMain = (event: MouseEvent<HTMLAnchorElement>) => {
    event.preventDefault();
    document.getElementById(MAIN_ID)?.focus();
  };

  return (
    <div className="min-h-dvh bg-slate-50 lg:flex">
      <a
        href={`#${MAIN_ID}`}
        onClick={skipToMain}
        className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-lg focus:bg-white focus:px-4 focus:py-3 focus:text-sm focus:font-medium focus:text-indigo-700 focus:shadow-lg focus:outline-2 focus:outline-indigo-600"
      >
        Skip to main content
      </a>
      <aside className="hidden lg:sticky lg:top-0 lg:flex lg:h-dvh lg:w-64 lg:shrink-0 lg:flex-col lg:gap-6 lg:border-r lg:border-slate-200 lg:bg-white lg:p-4">
        <div className="px-3 pt-2">
          <Brand />
        </div>
        <nav aria-label="Main" className="flex-1 overflow-y-auto">
          <NavList items={items} />
        </nav>
        <UserSummary />
      </aside>

      <div className="flex min-h-dvh min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 flex h-14 items-center gap-2 border-b border-slate-200 bg-white px-2 sm:px-4 lg:hidden">
          {/* Phones open the drawer from the "More" tab instead. */}
          <div className="hidden sm:block">
            <Button
              variant="ghost"
              aria-label="Open menu"
              className="px-3"
              onClick={() => setDrawerOpen(true)}
            >
              <Menu aria-hidden="true" className="size-5" />
            </Button>
          </div>
          <span className="px-2 sm:px-0">
            <Brand />
          </span>
        </header>
        <main
          id={MAIN_ID}
          tabIndex={-1}
          className="mx-auto w-full max-w-5xl flex-1 p-4 pb-24 focus:outline-none sm:p-6 lg:p-8"
        >
          <Outlet />
        </main>
      </div>

      <BottomTabs items={tabItemsFor(user.role)} onMore={() => setDrawerOpen(true)} />
      {drawerOpen && <NavDrawer items={items} onClose={closeDrawer} />}
    </div>
  );
}
