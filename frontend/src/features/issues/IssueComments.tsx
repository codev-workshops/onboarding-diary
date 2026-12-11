"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Alert, Badge, Button, Card, EmptyState, Modal, Spinner, Textarea } from "@/components/ui";
import { applyFieldErrors, errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import type { UserProfile } from "@/features/auth/AuthContext";
import { issuesApi, type IssueComment } from "./api";
import { formatTimestamp } from "./IssueBadges";
import { commentFormSchema } from "./schemas";

const ROLE_LABELS: Record<UserProfile["role"], string> = { ADMIN: "Admin", MANAGER: "Manager", RECRUIT: "Recruit" };

export function IssueComments({ issueId, user }: { issueId: number; user: UserProfile }) {
  const queryClient = useQueryClient();
  const [banner, setBanner] = useState<{ tone: "success" | "danger"; text: string } | null>(null);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [deletingComment, setDeletingComment] = useState<IssueComment | null>(null);

  const commentsQuery = useQuery({
    queryKey: ["issues", issueId, "comments"],
    queryFn: () => issuesApi.listComments(issueId),
  });

  const addForm = useZodForm(commentFormSchema, { defaultValues: { body: "" } });

  const addMutation = useMutation({
    mutationFn: (body: string) => issuesApi.addComment(issueId, { body }),
    onSuccess: async () => {
      addForm.reset({ body: "" });
      setBanner({ tone: "success", text: "Comment added." });
      await queryClient.invalidateQueries({ queryKey: ["issues", issueId, "comments"] });
    },
    onError: (error) => {
      if (!applyFieldErrors(error, addForm.setError, ["body"])) {
        setBanner({ tone: "danger", text: errorMessage(error) });
      }
    },
  });

  const updateMutation = useMutation({
    mutationFn: ({ commentId, body }: { commentId: number; body: string }) =>
      issuesApi.updateComment(issueId, commentId, { body }),
    onSuccess: async () => {
      setEditingId(null);
      setBanner({ tone: "success", text: "Comment updated." });
      await queryClient.invalidateQueries({ queryKey: ["issues", issueId, "comments"] });
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (commentId: number) => issuesApi.deleteComment(issueId, commentId),
    onSuccess: async () => {
      setDeletingComment(null);
      setBanner({ tone: "success", text: "Comment deleted." });
      await queryClient.invalidateQueries({ queryKey: ["issues", issueId, "comments"] });
    },
    onError: (error) => {
      setDeletingComment(null);
      setBanner({ tone: "danger", text: errorMessage(error) });
    },
  });

  const onAddComment = addForm.handleSubmit(async ({ body }) => {
    setBanner(null);
    await addMutation.mutateAsync(body).catch(() => {});
  });

  const comments = commentsQuery.data ?? [];

  return (
    <Card data-testid="issue-comments-section">
      <h2 className="text-lg font-semibold">Comments ({comments.length})</h2>

      {banner ? (
        <Alert tone={banner.tone} className="mt-4" data-testid="comments-banner">
          {banner.text}
        </Alert>
      ) : null}

      <div className="mt-4">
        {commentsQuery.isPending ? (
          <div className="py-6">
            <Spinner showLabel label="Loading comments…" data-testid="comments-loading" />
          </div>
        ) : commentsQuery.isError ? (
          <Alert tone="danger" title="Could not load comments" data-testid="comments-error">
            <p>{errorMessage(commentsQuery.error)}</p>
            <Button
              variant="secondary"
              className="mt-3"
              onClick={() => commentsQuery.refetch()}
              data-testid="comments-retry"
            >
              Retry
            </Button>
          </Alert>
        ) : comments.length === 0 ? (
          <EmptyState
            title="No comments yet"
            description="Add a comment below to share updates or ask a follow-up question."
            data-testid="comments-empty"
          />
        ) : (
          <ol className="flex flex-col gap-3" data-testid="comments-list">
            {comments.map((comment) => {
              const isAuthor = comment.authorId === user.id;
              const canDelete = isAuthor || user.role === "ADMIN";
              const isEditing = editingId === comment.id;

              return (
                <li
                  key={comment.id}
                  className="rounded-control border-border bg-neutral-soft/40 border p-4"
                  data-testid={`comment-item-${comment.id}`}
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-2 text-sm">
                      <span className="font-semibold" data-testid={`comment-author-${comment.id}`}>
                        {comment.authorName}
                      </span>
                      {comment.authorRole ? <Badge tone="neutral">{ROLE_LABELS[comment.authorRole]}</Badge> : null}
                      <span className="text-muted text-xs">{formatTimestamp(comment.createdAt)}</span>
                      {comment.updatedAt !== comment.createdAt ? (
                        <span className="text-muted text-xs">(edited)</span>
                      ) : null}
                    </div>

                    {!isEditing && (isAuthor || canDelete) ? (
                      <div className="flex flex-wrap gap-2">
                        {isAuthor ? (
                          <Button
                            variant="ghost"
                            className="px-2 py-1 text-xs"
                            onClick={() => {
                              setBanner(null);
                              setEditingId(comment.id);
                            }}
                            data-testid={`comment-edit-${comment.id}`}
                          >
                            Edit
                          </Button>
                        ) : null}
                        {canDelete ? (
                          <Button
                            variant="ghost"
                            className="text-danger px-2 py-1 text-xs"
                            onClick={() => {
                              setBanner(null);
                              setDeletingComment(comment);
                            }}
                            data-testid={`comment-delete-${comment.id}`}
                          >
                            Delete
                          </Button>
                        ) : null}
                      </div>
                    ) : null}
                  </div>

                  {isEditing ? (
                    <EditCommentForm
                      comment={comment}
                      onCancel={() => setEditingId(null)}
                      onSave={async (body) => {
                        await updateMutation.mutateAsync({ commentId: comment.id, body });
                      }}
                    />
                  ) : (
                    <p
                      className="mt-2 text-sm break-words whitespace-pre-wrap"
                      data-testid={`comment-body-${comment.id}`}
                    >
                      {comment.body}
                    </p>
                  )}
                </li>
              );
            })}
          </ol>
        )}
      </div>

      <form onSubmit={onAddComment} noValidate className="mt-6 flex flex-col gap-3" data-testid="add-comment-form">
        <Textarea
          label="Add a comment"
          placeholder="Write a comment…"
          rows={3}
          error={addForm.formState.errors.body?.message}
          data-testid="comment-body-input"
          {...addForm.register("body")}
        />
        <Button type="submit" loading={addMutation.isPending} className="self-start" data-testid="comment-submit">
          Post comment
        </Button>
      </form>

      <Modal
        open={Boolean(deletingComment)}
        title="Delete comment"
        onClose={() => setDeletingComment(null)}
        data-testid="delete-comment-modal"
        footer={
          <>
            <Button
              variant="secondary"
              onClick={() => setDeletingComment(null)}
              disabled={deleteMutation.isPending}
              data-testid="cancel-delete-comment"
            >
              Cancel
            </Button>
            <Button
              variant="danger"
              loading={deleteMutation.isPending}
              onClick={() => {
                if (deletingComment) deleteMutation.mutate(deletingComment.id);
              }}
              data-testid="confirm-delete-comment"
            >
              Delete comment
            </Button>
          </>
        }
      >
        <p className="text-muted text-sm">
          Are you sure you want to delete this comment? This action cannot be undone.
        </p>
      </Modal>
    </Card>
  );
}

function EditCommentForm({
  comment,
  onCancel,
  onSave,
}: {
  comment: IssueComment;
  onCancel: () => void;
  onSave: (body: string) => Promise<void>;
}) {
  const [editError, setEditError] = useState<string | null>(null);
  const form = useZodForm(commentFormSchema, { defaultValues: { body: comment.body } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async ({ body }) => {
    setEditError(null);
    try {
      await onSave(body);
    } catch (error) {
      if (!applyFieldErrors(error, form.setError, ["body"])) {
        setEditError(errorMessage(error));
      }
    }
  });

  return (
    <form
      onSubmit={onSubmit}
      noValidate
      className="mt-3 flex flex-col gap-3"
      data-testid={`comment-edit-form-${comment.id}`}
    >
      {editError ? <Alert tone="danger">{editError}</Alert> : null}
      <Textarea
        label="Edit comment"
        rows={3}
        error={errors.body?.message}
        data-testid={`comment-edit-input-${comment.id}`}
        {...form.register("body")}
      />
      <div className="flex flex-wrap gap-2">
        <Button type="submit" loading={isSubmitting} data-testid={`comment-edit-save-${comment.id}`}>
          Save
        </Button>
        <Button
          variant="secondary"
          onClick={onCancel}
          disabled={isSubmitting}
          data-testid={`comment-edit-cancel-${comment.id}`}
        >
          Cancel
        </Button>
      </div>
    </form>
  );
}
