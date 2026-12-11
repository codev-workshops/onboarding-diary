import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireAuth } from "@/components/auth";
import { FeedbackView } from "@/features/feedback/FeedbackView";

export const metadata: Metadata = { title: "Feedback" };

export default function FeedbackPage() {
  return (
    <RequireAuth>
      <Suspense>
        <FeedbackView />
      </Suspense>
    </RequireAuth>
  );
}
