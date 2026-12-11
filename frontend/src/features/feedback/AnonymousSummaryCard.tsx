"use client";

import { useQuery } from "@tanstack/react-query";
import { Alert, Badge, Button, Card, Spinner } from "@/components/ui";
import { errorMessage } from "@/lib/api/errors";
import { getAnonymousFeedbackSummary } from "./api";

export function AnonymousSummaryCard() {
  const summaryQuery = useQuery({
    queryKey: ["feedback", "anonymous-summary"],
    queryFn: () => getAnonymousFeedbackSummary(),
  });

  return (
    <Card className="mb-6" data-testid="anonymous-feedback-summary">
      <div className="flex flex-col gap-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-base font-semibold">Anonymous team feedback summary</h2>
            <p className="text-muted text-xs">Aggregated recruit feedback with identities and timestamps removed.</p>
          </div>
          {summaryQuery.data ? (
            <Badge tone={summaryQuery.data.eligible ? "info" : "neutral"} data-testid="anonymous-summary-cohort">
              Cohort: {summaryQuery.data.cohortSize} {summaryQuery.data.cohortSize === 1 ? "recruit" : "recruits"}
            </Badge>
          ) : null}
        </div>

        {summaryQuery.isLoading ? (
          <div className="py-4">
            <Spinner label="Loading anonymous feedback summary…" showLabel data-testid="anonymous-summary-loading" />
          </div>
        ) : summaryQuery.isError ? (
          <Alert tone="danger" title="Could not load anonymous feedback summary" data-testid="anonymous-summary-error">
            <div className="flex flex-col gap-2">
              <span>{errorMessage(summaryQuery.error)}</span>
              <Button
                variant="secondary"
                className="self-start"
                onClick={() => summaryQuery.refetch()}
                data-testid="anonymous-summary-retry"
              >
                Retry
              </Button>
            </div>
          </Alert>
        ) : summaryQuery.data && !summaryQuery.data.eligible ? (
          <Alert tone="info" title="Privacy threshold not met" data-testid="anonymous-summary-suppressed">
            Anonymous feedback is only shown for groups of {summaryQuery.data.minCohortSize} or more recruits (currently{" "}
            {summaryQuery.data.cohortSize}).
          </Alert>
        ) : summaryQuery.data ? (
          <div className="flex flex-col gap-4">
            <dl className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <div className="rounded-control border-border bg-neutral-soft border p-3">
                <dt className="text-muted text-xs font-medium">Cohort size</dt>
                <dd className="mt-1 text-lg font-semibold" data-testid="anonymous-summary-cohort-size">
                  {summaryQuery.data.cohortSize}
                </dd>
              </div>
              <div className="rounded-control border-border bg-neutral-soft border p-3">
                <dt className="text-muted text-xs font-medium">Anonymous submissions</dt>
                <dd className="mt-1 text-lg font-semibold" data-testid="anonymous-summary-count">
                  {summaryQuery.data.feedbackCount ?? 0}
                </dd>
              </div>
              <div className="rounded-control border-border bg-neutral-soft border p-3">
                <dt className="text-muted text-xs font-medium">Average rating</dt>
                <dd className="mt-1 text-lg font-semibold" data-testid="anonymous-summary-rating">
                  {summaryQuery.data.averageRating !== null
                    ? `${summaryQuery.data.averageRating.toFixed(1)} / 5`
                    : "No ratings"}
                </dd>
              </div>
            </dl>

            {summaryQuery.data.comments.length > 0 ? (
              <div className="flex flex-col gap-2">
                <h3 className="text-sm font-medium">Anonymous comments</h3>
                <ul className="flex flex-col gap-2" data-testid="anonymous-comments-list">
                  {summaryQuery.data.comments.map((comment, index) => (
                    <li
                      key={`${index}-${comment.slice(0, 24)}`}
                      className="rounded-control border-border bg-neutral-soft border p-3 text-sm whitespace-pre-wrap"
                      data-testid="anonymous-comment-item"
                    >
                      {comment}
                    </li>
                  ))}
                </ul>
              </div>
            ) : (
              <p className="text-muted text-sm" data-testid="anonymous-comments-empty">
                No anonymous feedback has been submitted yet.
              </p>
            )}
          </div>
        ) : null}
      </div>
    </Card>
  );
}
