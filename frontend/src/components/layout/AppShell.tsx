"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useState, type ReactNode } from "react";
import { Badge, Button } from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { GlobalSearchBox } from "@/features/search/GlobalSearchBox";
import { isActive, navItemsFor } from "./navigation";

export function AppShell({ children }: { children: ReactNode }) {
  const { user, logout } = useAuth();
  const pathname = usePathname();
  const router = useRouter();
  const [menuOpen, setMenuOpen] = useState(false);
  const [signingOut, setSigningOut] = useState(false);

  async function signOut() {
    setSigningOut(true);
    setMenuOpen(false);
    await logout();
    setSigningOut(false);
    router.replace("/login");
  }

  return (
    <div className="flex min-h-screen flex-col">
      <header className="border-border bg-surface border-b" data-testid="app-header">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-3 px-4 py-3">
          <Link href="/" className="text-lg font-semibold" data-testid="app-title">
            Onboarding Diary
          </Link>
          {user ? (
            <>
              <div className="order-3 w-full md:order-none md:w-auto">
                <GlobalSearchBox />
              </div>
              <Button
                variant="secondary"
                className="md:hidden"
                aria-expanded={menuOpen}
                aria-controls="main-nav"
                onClick={() => setMenuOpen((open) => !open)}
                data-testid="nav-menu-toggle"
              >
                Menu
              </Button>
              <nav
                id="main-nav"
                aria-label="Main"
                className={`${menuOpen ? "flex" : "hidden"} w-full flex-col gap-3 md:flex md:w-auto md:flex-row md:items-center`}
                data-testid="app-nav"
              >
                <ul className="flex flex-col gap-1 text-sm md:flex-row md:items-center md:gap-1">
                  {navItemsFor(user.role).map((item) => {
                    const active = isActive(pathname, item.href);
                    return (
                      <li key={item.href}>
                        <Link
                          href={item.href}
                          aria-current={active ? "page" : undefined}
                          onClick={() => setMenuOpen(false)}
                          className={`rounded-control block px-3 py-2 font-medium ${
                            active
                              ? "bg-primary-soft text-primary"
                              : "text-muted hover:bg-neutral-soft hover:text-foreground"
                          }`}
                          data-testid={item.testId}
                        >
                          {item.label}
                        </Link>
                      </li>
                    );
                  })}
                </ul>
                <div className="border-border flex items-center gap-3 border-t pt-3 md:border-t-0 md:border-l md:pt-0 md:pl-3">
                  <span className="flex items-center gap-2 text-sm" data-testid="nav-user">
                    <span className="font-medium">{user.fullName}</span>
                    <Badge tone="info" data-testid="nav-user-role">
                      {user.role}
                    </Badge>
                  </span>
                  <Button variant="secondary" onClick={signOut} loading={signingOut} data-testid="nav-sign-out">
                    Sign out
                  </Button>
                </div>
              </nav>
            </>
          ) : null}
        </div>
      </header>
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-8" data-testid="app-main">
        {children}
      </main>
      <footer className="border-border text-muted border-t py-4 text-center text-xs" data-testid="app-footer">
        Onboarding Diary
      </footer>
    </div>
  );
}
