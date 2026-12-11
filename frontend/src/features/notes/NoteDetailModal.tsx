"use client";

import { Badge, Button, Modal } from "@/components/ui";
import type { Note } from "./api";

type NoteDetailModalProps = {
  note: Note | null;
  currentUserId: number;
  currentUserName: string;
  onClose: () => void;
  onEdit: (note: Note) => void;
  onDelete: (note: Note) => void;
};

function formatTimestamp(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
}

export function NoteDetailModal({
  note,
  currentUserId,
  currentUserName,
  onClose,
  onEdit,
  onDelete,
}: NoteDetailModalProps) {
  const isAuthor = note !== null && note.authorId === currentUserId;

  return (
    <Modal
      open={note !== null}
      title={note?.title ?? "Diary note"}
      onClose={onClose}
      data-testid="note-detail-modal"
      footer={
        <>
          {isAuthor && note ? (
            <>
              <Button variant="secondary" onClick={() => onEdit(note)} data-testid="note-detail-edit">
                Edit
              </Button>
              <Button variant="danger" onClick={() => onDelete(note)} data-testid="note-detail-delete">
                Delete
              </Button>
            </>
          ) : null}
          <Button variant="secondary" onClick={onClose} data-testid="note-detail-close">
            Close
          </Button>
        </>
      }
    >
      {note ? (
        <div className="flex flex-col gap-4">
          <div className="flex flex-wrap items-center gap-2 text-sm">
            <Badge tone={note.isPrivate ? "neutral" : "info"} data-testid="note-detail-visibility">
              {note.isPrivate ? "Private" : "Shared"}
            </Badge>
            <span className="text-muted" data-testid="note-detail-date">
              Entry date: {note.entryDate}
            </span>
            <span className="text-muted" aria-hidden="true">
              ·
            </span>
            <span className="text-muted" data-testid="note-detail-author">
              {isAuthor ? `${currentUserName} (You)` : note.authorName}
            </span>
          </div>

          <div
            className="rounded-control border-border bg-background max-h-80 overflow-y-auto border p-4 text-sm break-words whitespace-pre-wrap"
            data-testid="note-detail-body"
          >
            {note.body}
          </div>

          <dl className="text-muted flex flex-wrap gap-x-6 gap-y-1 text-xs">
            <div className="flex gap-1.5">
              <dt>Created:</dt>
              <dd>{formatTimestamp(note.createdAt)}</dd>
            </div>
            <div className="flex gap-1.5">
              <dt>Updated:</dt>
              <dd>{formatTimestamp(note.updatedAt)}</dd>
            </div>
          </dl>
        </div>
      ) : null}
    </Modal>
  );
}
