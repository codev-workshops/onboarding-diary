import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth";
import { FeaturePlaceholder } from "@/components/layout/FeaturePlaceholder";

export const metadata: Metadata = { title: "Issues" };

export default function IssuesPage() {
  return (
    <RequireAuth>
      <FeaturePlaceholder
        title="Issues"
        description="Blockers and questions raised during onboarding."
        testId="issues-page"
      />
    </RequireAuth>
  );
}
