"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useCallback, useState } from "react";
import { Alert, Button, Modal } from "@/components/ui";
import { errorMessage } from "@/lib/api/errors";
import { deleteTask, type TaskResponse } from "./api";

export type DeleteTaskModalProps = {
  task: TaskResponse | null;
  onClose: () => void;
  onSuccess: (message: string) => void;
};

export function DeleteTaskModal({ task, onClose, onSuccess }: DeleteTaskModalProps) {
  const queryClient = useQueryClient();
  const [serverError, setServerError] = useState<string | null>(null);

  const handleClose = useCallback(() => {
    setServerError(null);
    onClose();
  }, [onClose]);

  const mutation = useMutation({
    mutationFn: (id: number) => deleteTask(id),
    onMutate: () => {
      setServerError(null);
    },
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ["tasks"] }),
        queryClient.invalidateQueries({ queryKey: ["dashboard"] }),
      ]);
      onSuccess("Task deleted.");
      handleClose();
    },
    onError: (error) => {
      setServerError(errorMessage(error));
    },
  });

  return (
    <Modal
      open={task !== null}
      title="Delete task"
      onClose={handleClose}
      data-testid="task-delete-modal"
      footer={
        <>
          <Button
            variant="secondary"
            onClick={handleClose}
            disabled={mutation.isPending}
            data-testid="task-delete-cancel"
          >
            Cancel
          </Button>
          <Button
            variant="danger"
            loading={mutation.isPending}
            onClick={() => task && mutation.mutate(task.id)}
            data-testid="task-delete-confirm"
          >
            Delete
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        {serverError ? (
          <Alert tone="danger" data-testid="task-delete-error">
            {serverError}
          </Alert>
        ) : null}
        <p className="text-muted text-sm">
          Are you sure you want to delete <span className="text-foreground font-semibold">{task?.title}</span>? This
          action cannot be undone.
        </p>
      </div>
    </Modal>
  );
}
