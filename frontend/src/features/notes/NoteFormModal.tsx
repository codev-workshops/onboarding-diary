"use client";

import { useId, useState } from "react";
import { useWatch } from "react-hook-form";
import { Alert, Button, Input, Modal, Textarea } from "@/components/ui";
import { applyFieldErrors, errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import type { Note, NoteRequest } from "./api";
import { NOTE_BODY_MAX, NOTE_TITLE_MAX, noteSchema, todayIsoDate, type NoteFormValues } from "./schemas";

type NoteFormModalProps = {
  open: boolean;
  /** Note being edited, or null when creating a new note. */
  note: Note | null;
  onClose: () => void;
  onSave: (values: NoteRequest, existingId: number | null) => Promise<void>;
};

export function NoteFormModal({ open, note, onClose, onSave }: NoteFormModalProps) {
  const isEditing = note !== null;
  const checkboxId = useId();
  const hintId = `${checkboxId}-hint`;
  const [submitError, setSubmitError] = useState<string | null>(null);

  const form = useZodForm(noteSchema, {
    defaultValues: {
      entryDate: note?.entryDate ?? todayIsoDate(),
      title: note?.title ?? "",
      body: note?.body ?? "",
      isPrivate: note?.isPrivate ?? true,
    },
  });

  const { errors, isSubmitting } = form.formState;
  const bodyValue = useWatch({ control: form.control, name: "body" }) ?? "";
  const isPrivate = useWatch({ control: form.control, name: "isPrivate" }) ?? true;

  const handleSubmit = form.handleSubmit(async (values: NoteFormValues) => {
    setSubmitError(null);
    try {
      await onSave(values, note?.id ?? null);
      onClose();
    } catch (error) {
      if (!applyFieldErrors(error, form.setError, ["entryDate", "title", "body", "isPrivate"])) {
        setSubmitError(errorMessage(error));
      }
    }
  });

  return (
    <Modal
      open={open}
      title={isEditing ? "Edit diary note" : "New diary note"}
      onClose={onClose}
      data-testid="note-form-modal"
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={isSubmitting} data-testid="note-form-cancel">
            Cancel
          </Button>
          <Button type="submit" form="note-editor-form" loading={isSubmitting} data-testid="note-form-submit">
            {isEditing ? "Save changes" : "Create note"}
          </Button>
        </>
      }
    >
      <form
        id="note-editor-form"
        onSubmit={handleSubmit}
        noValidate
        className="flex max-h-[65vh] flex-col gap-4 overflow-y-auto pr-1"
        data-testid="note-form"
      >
        {submitError ? (
          <Alert tone="danger" data-testid="note-form-error">
            {submitError}
          </Alert>
        ) : null}

        <Input
          label="Entry date"
          type="date"
          error={errors.entryDate?.message}
          data-testid="note-entry-date-input"
          {...form.register("entryDate")}
        />

        <Input
          label="Title"
          maxLength={NOTE_TITLE_MAX}
          placeholder="Summary of today's onboarding progress"
          error={errors.title?.message}
          data-testid="note-title-input"
          {...form.register("title")}
        />

        <Textarea
          label="Note"
          rows={6}
          maxLength={NOTE_BODY_MAX}
          placeholder="Write your reflections, takeaways, or questions…"
          hint={`${bodyValue.length.toLocaleString()} / ${NOTE_BODY_MAX.toLocaleString()} characters`}
          error={errors.body?.message}
          data-testid="note-body-input"
          {...form.register("body")}
        />

        <div className="rounded-control border-border bg-neutral-soft flex flex-col gap-1.5 border p-3">
          <label htmlFor={checkboxId} className="inline-flex cursor-pointer items-center gap-2.5 text-sm font-medium">
            <input
              id={checkboxId}
              type="checkbox"
              aria-describedby={hintId}
              className="accent-primary focus-visible:outline-primary size-4 rounded focus-visible:outline-2 focus-visible:outline-offset-2"
              data-testid="note-private-toggle"
              {...form.register("isPrivate")}
            />
            <span>Keep this note private</span>
          </label>
          <p id={hintId} className="text-muted text-xs" data-testid="note-privacy-hint">
            {isPrivate
              ? "Private — only you can read this note (not even managers or admins)."
              : "Shared — visible to you and your manager."}
          </p>
        </div>
      </form>
    </Modal>
  );
}
