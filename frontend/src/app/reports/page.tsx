import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireRole } from "@/components/auth";
import { ReportsView } from "@/features/reports/ReportsView";

export const metadata: Metadata = { title: "Reports" };

export default function ReportsPage() {
  return (
    <RequireRole roles={["MANAGER", "ADMIN"]}>
      <Suspense>
        <ReportsView />
      </Suspense>
    </RequireRole>
  );
}
