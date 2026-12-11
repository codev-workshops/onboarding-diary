"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { Alert, buttonClasses } from "@/components/ui";
import { useAuth, type Role } from "@/features/auth/AuthContext";
import { RequireAuth } from "./RequireAuth";

/** Hides a page from roles that may not use it; the backend enforces the same rule. */
export function RequireRole({ roles, children }: { roles: Role[]; children: ReactNode }) {
  return (
    <RequireAuth>
      <RoleGate roles={roles}>{children}</RoleGate>
    </RequireAuth>
  );
}

function RoleGate({ roles, children }: { roles: Role[]; children: ReactNode }) {
  const { hasRole } = useAuth();
  if (hasRole(...roles)) return children;
  return (
    <div className="flex flex-col items-start gap-4">
      <Alert tone="danger" title="You do not have access to this page" data-testid="access-denied">
        This area is only available to {roles.map((role) => role.toLowerCase()).join(" and ")} accounts.
      </Alert>
      <Link href="/dashboard" className={buttonClasses("secondary")} data-testid="access-denied-dashboard">
        Back to dashboard
      </Link>
    </div>
  );
}
