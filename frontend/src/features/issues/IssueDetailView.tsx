"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Alert, Button, Card, Modal, PageHeader, Spinner } from "@/components/ui";
import { errorMessage } from "@/lib/api/errors";
import { useAuth } from "@/features/auth/useAuth";
import { issuesApi, type IssuePayload, type IssueStatus } from "./api";
import { canEditIssue, formatTimestamp, getStatusTransitions, PriorityBadge, StatusBadge } from "./IssueBadges";
import { IssueComments } from "./IssueComments";
import { IssueFormModal } from "./IssueFormModal";

type IssueDetailViewProps = {
  issueId: number;
  onBack: () => void;
  onDeleted?: () => void;
};

export function IssueDetailView({ issueId, onBack, onDeleted }: IssueDetailViewProps) {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const [banner, setBanner] = useState<{ tone: "success" | "danger"; text: string } | null>(null);
  const [editOpen, setEditOpen] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);

  const issueQuery = useQuery({
    queryKey: ["issues", issueId],
    queryFn: () => issuesApi.get(issueId),
  });

  const updateMutation = useMutation({
    mutationFn: (payload: IssuePayload) => issuesApi.update(issueId, payload),
    onSuccess: async (updated) => {
      queryClient.setQueryData(["issues", issueId], updated);
      await queryClient.invalidateQueries({ queryKey: ["issues"] });
      setBanner({ tone: "success", text: "Issue updated." });
    },
  });

  const transitionMutation = useMutation({
    mutationFn: (status: IssueStatus) => issuesApi.transitionStatus(issueId, status),
    onSuccess: async (updated) => {
      queryClient.setQueryData(["issues", issueId], updated);
      await queryClient.invalidateQueries({ queryKey: ["issues"] });
      setBanner({
        tone: "success",
        text: `Issue status changed to ${updated.status.replace("_", " ").toLowerCase()}.`,
      });
    },
    onError: (error) => {
      setBanner({ tone: "danger", text: errorMessage(error) });
    },
  });

  const deleteMutation = useMutation({
    mutationFn: () => issuesApi.remove(issueId),
    onSuccess: async () => {
      setDeleteOpen(false);
      await queryClient.invalidateQueries({ queryKey: ["issues"] });
      onDeleted?.();
      onBack();
    },
    onError: (error) => {
      setDeleteOpen(false);
      setBanner({ tone: "danger", text: errorMessage(error) });
    },
  });

  if (!user) return null;

  if (issueQuery.isPending) {
    return (
      <div className="py-12" data-testid="issue-detail-loading">
        <Spinner showLabel label="Loading issue…" />
      </div>
    );
  }

  if (issueQuery.isError) {
    return (
      <div className="flex flex-col gap-4" data-testid="issue-detail-error">
        <div>
          <Button variant="secondary" onClick={onBack} data-testid="issue-detail-back">
            Back to issues
          </Button>
        </div>
        <Alert tone="danger" title="Could not load issue">
          <p>{errorMessage(issueQuery.error)}</p>
          <Button
            variant="secondary"
            className="mt-3"
            onClick={() => issueQuery.refetch()}
            data-testid="issue-detail-retry"
          >
            Retry
          </Button>
        </Alert>
      </div>
    );
  }

  const issue = issueQuery.data;
  const editable = canEditIssue(user, issue);
  const deletable = user.role === "ADMIN";
  const transitions = getStatusTransitions(user, issue);

  return (
    <div className="flex flex-col gap-6" data-testid="issue-detail-view">
      <div>
        <Button variant="secondary" onClick={onBack} data-testid="issue-detail-back">
          Back to issues
        </Button>
      </div>

      <PageHeader
        title={issue.title}
        description={`Issue #${issue.id}`}
        actions={
          <>
            {editable ? (
              <Button variant="secondary" onClick={() => setEditOpen(true)} data-testid="edit-issue-button">
                Edit issue
              </Button>
            ) : null}
            {deletable ? (
              <Button variant="danger" onClick={() => setDeleteOpen(true)} data-testid="delete-issue-button">
                Delete issue
              </Button>
            ) : null}
          </>
        }
      />

      {banner ? (
        <Alert tone={banner.tone} data-testid="issue-detail-banner">
          {banner.text}
        </Alert>
      ) : null}

      <Card data-testid="issue-detail-card">
        <div className="flex flex-wrap items-center gap-2">
          <StatusBadge status={issue.status} data-testid="issue-detail-status" />
          <PriorityBadge priority={issue.priority} data-testid="issue-detail-priority" />
        </div>

        <p className="mt-4 text-sm break-words whitespace-pre-wrap" data-testid="issue-detail-description">
          {issue.description}
        </p>

        <dl className="border-border mt-6 grid grid-cols-1 gap-4 border-t pt-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
          <div>
            <dt className="text-muted">Reporter</dt>
            <dd className="mt-1 font-medium" data-testid="issue-detail-reporter">
              {issue.reporterName}
            </dd>
          </div>
          <div>
            <dt className="text-muted">Assignee</dt>
            <dd className="mt-1 font-medium" data-testid="issue-detail-assignee">
              {issue.assigneeName ?? "Unassigned"}
            </dd>
          </div>
          <div>
            <dt className="text-muted">Related task</dt>
            <dd className="mt-1 font-medium" data-testid="issue-detail-task">
              {issue.taskId ? `Task #${issue.taskId}` : "—"}
            </dd>
          </div>
          <div>
            <dt className="text-muted">Created</dt>
            <dd className="mt-1 font-medium">{formatTimestamp(issue.createdAt)}</dd>
          </div>
          {issue.resolvedAt ? (
            <div>
              <dt className="text-muted">Resolved</dt>
              <dd className="mt-1 font-medium" data-testid="issue-detail-resolved-at">
                {formatTimestamp(issue.resolvedAt)}
              </dd>
            </div>
          ) : null}
        </dl>

        {transitions.length > 0 ? (
          <div className="border-border mt-6 border-t pt-4" data-testid="issue-status-actions">
            <p className="text-muted mb-3 text-xs font-semibold tracking-wide uppercase">Update status</p>
            <div className="flex flex-wrap gap-2">
              {transitions.map((action) => (
                <Button
                  key={action.key}
                  variant={action.variant}
                  loading={transitionMutation.isPending && transitionMutation.variables === action.nextStatus}
                  disabled={transitionMutation.isPending}
                  onClick={() => {
                    setBanner(null);
                    transitionMutation.mutate(action.nextStatus);
                  }}
                  data-testid={`issue-transition-${action.key}`}
                >
                  {action.label}
                </Button>
              ))}
            </div>
          </div>
        ) : null}
      </Card>

      <IssueComments issueId={issue.id} user={user} />

      <IssueFormModal
        open={editOpen}
        mode="edit"
        initialIssue={issue}
        onClose={() => setEditOpen(false)}
        onSubmitIssue={async (payload) => {
          await updateMutation.mutateAsync(payload);
        }}
      />

      <Modal
        open={deleteOpen}
        title="Delete issue"
        onClose={() => setDeleteOpen(false)}
        data-testid="delete-issue-modal"
        footer={
          <>
            <Button
              variant="secondary"
              onClick={() => setDeleteOpen(false)}
              disabled={deleteMutation.isPending}
              data-testid="cancel-delete-issue"
            >
              Cancel
            </Button>
            <Button
              variant="danger"
              loading={deleteMutation.isPending}
              onClick={() => deleteMutation.mutate()}
              data-testid="confirm-delete-issue"
            >
              Delete issue
            </Button>
          </>
        }
      >
        <p className="text-muted text-sm">
          Are you sure you want to delete &ldquo;{issue.title}&rdquo;? All comments on this issue will also be removed.
        </p>
      </Modal>
    </div>
  );
}
