import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth";
import { FeaturePlaceholder } from "@/components/layout/FeaturePlaceholder";

export const metadata: Metadata = { title: "Tasks" };

export default function TasksPage() {
  return (
    <RequireAuth>
      <FeaturePlaceholder title="Tasks" description="Your onboarding checklist." testId="tasks-page" />
    </RequireAuth>
  );
}
