import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireAuth } from "@/components/auth";
import { Spinner } from "@/components/ui";
import { IssuesView } from "@/features/issues/IssuesView";

export const metadata: Metadata = { title: "Issues" };

export default function IssuesPage() {
  return (
    <RequireAuth>
      <Suspense fallback={<Spinner showLabel label="Loading issues…" />}>
        <IssuesView />
      </Suspense>
    </RequireAuth>
  );
}
