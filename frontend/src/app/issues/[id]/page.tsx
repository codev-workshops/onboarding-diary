import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireAuth } from "@/components/auth";
import { Spinner } from "@/components/ui";
import { IssuePageClient } from "@/features/issues/IssuePageClient";

export const metadata: Metadata = { title: "Issue details" };

async function IssueDetailParams({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <IssuePageClient id={id} />;
}

export default function IssueDetailPage({ params }: { params: Promise<{ id: string }> }) {
  return (
    <RequireAuth>
      <Suspense fallback={<Spinner showLabel label="Loading issue…" />}>
        <IssueDetailParams params={params} />
      </Suspense>
    </RequireAuth>
  );
}
