"use client";

import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { Spinner } from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";

/** Renders children only for signed-in users; others go to /login and come back afterwards. */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { status, signedOut } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status !== "unauthenticated") return;
    if (signedOut) {
      router.replace("/login");
      return;
    }
    const next = `${window.location.pathname}${window.location.search}`;
    router.replace(`/login?next=${encodeURIComponent(next)}`);
  }, [status, signedOut, router]);

  if (status !== "authenticated") {
    return (
      <div className="flex justify-center py-16">
        <Spinner label="Checking your session…" data-testid="auth-loading" />
      </div>
    );
  }
  return children;
}
