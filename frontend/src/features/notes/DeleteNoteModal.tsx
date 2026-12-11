"use client";

import { useState } from "react";
import { Alert, Button, Modal } from "@/components/ui";
import { errorMessage } from "@/lib/api/errors";
import type { Note } from "./api";

type DeleteNoteModalProps = {
  note: Note | null;
  onClose: () => void;
  onConfirm: (id: number) => Promise<void>;
};

export function DeleteNoteModal({ note, onClose, onConfirm }: DeleteNoteModalProps) {
  const [isDeleting, setIsDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleConfirm = async () => {
    if (!note) return;
    setError(null);
    setIsDeleting(true);
    try {
      await onConfirm(note.id);
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <Modal
      open={note !== null}
      title="Delete diary note"
      onClose={onClose}
      data-testid="note-delete-modal"
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={isDeleting} data-testid="note-delete-cancel">
            Cancel
          </Button>
          <Button variant="danger" loading={isDeleting} onClick={handleConfirm} data-testid="note-delete-confirm">
            Delete note
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-3 text-sm">
        {error ? (
          <Alert tone="danger" data-testid="note-delete-error">
            {error}
          </Alert>
        ) : null}
        <p>
          Are you sure you want to delete <span className="font-semibold">{note?.title}</span>? This action cannot be
          undone.
        </p>
      </div>
    </Modal>
  );
}
