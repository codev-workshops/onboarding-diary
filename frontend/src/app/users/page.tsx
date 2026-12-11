import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireRole } from "@/components/auth";
import { Spinner } from "@/components/ui";
import { UsersView } from "@/features/users/UsersView";

export const metadata: Metadata = { title: "Users" };

export default function UsersPage() {
  return (
    <RequireRole roles={["MANAGER", "ADMIN"]}>
      <Suspense
        fallback={
          <div className="flex justify-center py-12">
            <Spinner showLabel label="Loading users…" />
          </div>
        }
      >
        <UsersView />
      </Suspense>
    </RequireRole>
  );
}
