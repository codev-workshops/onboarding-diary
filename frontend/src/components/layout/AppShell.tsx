import Link from "next/link";
import type { ReactNode } from "react";

export function AppShell({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col">
      <header className="border-border bg-surface border-b" data-testid="app-header">
        <div className="mx-auto flex max-w-5xl items-center justify-between px-4 py-4">
          <Link href="/" className="text-lg font-semibold" data-testid="app-title">
            Onboarding Diary
          </Link>
          <nav aria-label="Main" data-testid="app-nav">
            <ul className="text-muted flex gap-4 text-sm">
              <li>
                <Link href="/" className="hover:text-foreground">
                  Home
                </Link>
              </li>
            </ul>
          </nav>
        </div>
      </header>
      <main className="mx-auto w-full max-w-5xl flex-1 px-4 py-8" data-testid="app-main">
        {children}
      </main>
      <footer className="border-border text-muted border-t py-4 text-center text-xs" data-testid="app-footer">
        Onboarding Diary
      </footer>
    </div>
  );
}
