"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useCallback } from "react";
import { Alert, Button, Modal } from "@/components/ui";
import { errorMessage } from "@/lib/api/errors";
import { deleteFeedback, type FeedbackItem } from "./api";

type DeleteFeedbackModalProps = {
  item: FeedbackItem | null;
  onClose: () => void;
  onDeleted: () => void;
};

export function DeleteFeedbackModal({ item, onClose, onDeleted }: DeleteFeedbackModalProps) {
  const queryClient = useQueryClient();

  const mutation = useMutation({
    mutationFn: (id: number) => deleteFeedback(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["feedback"] });
      onDeleted();
      onClose();
    },
  });

  const { reset } = mutation;

  const handleClose = useCallback(() => {
    reset();
    onClose();
  }, [onClose, reset]);

  function handleConfirm() {
    if (!item) return;
    mutation.mutate(item.id);
  }

  return (
    <Modal
      open={item !== null}
      title="Delete feedback"
      onClose={handleClose}
      data-testid="feedback-delete-modal"
      footer={
        <>
          <Button variant="secondary" onClick={handleClose} data-testid="feedback-delete-cancel">
            Cancel
          </Button>
          <Button
            variant="danger"
            loading={mutation.isPending}
            onClick={handleConfirm}
            data-testid="feedback-delete-confirm"
          >
            Delete
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        {mutation.isError ? (
          <Alert tone="danger" data-testid="feedback-delete-error">
            {errorMessage(mutation.error)}
          </Alert>
        ) : null}
        {item ? (
          <p className="text-sm" data-testid="feedback-delete-message">
            Are you sure you want to permanently delete this feedback from{" "}
            <span className="font-semibold">{item.authorName}</span> to{" "}
            <span className="font-semibold">{item.recipientName}</span>? This action cannot be undone.
          </p>
        ) : null}
      </div>
    </Modal>
  );
}
