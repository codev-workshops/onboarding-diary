"use client";

import { useRouter } from "next/navigation";
import { Alert, Button } from "@/components/ui";
import { IssueDetailView } from "./IssueDetailView";

export function IssuePageClient({ id }: { id: string }) {
  const router = useRouter();
  const numericId = Number(id);

  if (!Number.isInteger(numericId) || numericId <= 0) {
    return (
      <div className="flex flex-col gap-4" data-testid="issue-invalid-id">
        <Alert tone="danger" title="Invalid issue ID">
          The requested issue could not be found.
        </Alert>
        <div>
          <Button variant="secondary" onClick={() => router.push("/issues")} data-testid="issue-detail-back">
            Back to issues
          </Button>
        </div>
      </div>
    );
  }

  return <IssueDetailView issueId={numericId} onBack={() => router.push("/issues")} />;
}
