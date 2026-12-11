import type { Metadata } from "next";
import { RequireRole } from "@/components/auth";
import { FeaturePlaceholder } from "@/components/layout/FeaturePlaceholder";

export const metadata: Metadata = { title: "Reports" };

export default function ReportsPage() {
  return (
    <RequireRole roles={["MANAGER", "ADMIN"]}>
      <FeaturePlaceholder title="Reports" description="Progress reports for your team." testId="reports-page" />
    </RequireRole>
  );
}
