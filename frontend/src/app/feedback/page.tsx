import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth";
import { FeaturePlaceholder } from "@/components/layout/FeaturePlaceholder";

export const metadata: Metadata = { title: "Feedback" };

export default function FeedbackPage() {
  return (
    <RequireAuth>
      <FeaturePlaceholder
        title="Feedback"
        description="Feedback between recruits and managers."
        testId="feedback-page"
      />
    </RequireAuth>
  );
}
