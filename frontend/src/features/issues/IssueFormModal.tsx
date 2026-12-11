"use client";

import { useState } from "react";
import { Alert, Button, Input, Modal, Select, Textarea } from "@/components/ui";
import { applyFieldErrors, errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import type { Issue, IssuePayload } from "./api";
import { PRIORITY_OPTIONS } from "./IssueBadges";
import { issueFormSchema, type IssueFormValues } from "./schemas";

type IssueFormModalProps = {
  open: boolean;
  mode: "create" | "edit";
  initialIssue?: Issue;
  onClose: () => void;
  onSubmitIssue: (payload: IssuePayload) => Promise<void>;
};

function defaultValuesFor(issue?: Issue): IssueFormValues {
  return {
    title: issue?.title ?? "",
    description: issue?.description ?? "",
    priority: issue?.priority ?? "MEDIUM",
    taskId: issue?.taskId ? String(issue.taskId) : "",
  };
}

export function IssueFormModal({ open, mode, initialIssue, onClose, onSubmitIssue }: IssueFormModalProps) {
  const isEdit = mode === "edit";
  const modalTestId = isEdit ? "edit-issue-modal" : "raise-issue-modal";

  return (
    <Modal open={open} title={isEdit ? "Edit issue" : "Raise an issue"} onClose={onClose} data-testid={modalTestId}>
      {open ? (
        <IssueFormBody
          key={initialIssue ? `${initialIssue.id}-${initialIssue.updatedAt}` : "new"}
          isEdit={isEdit}
          initialIssue={initialIssue}
          onClose={onClose}
          onSubmitIssue={onSubmitIssue}
        />
      ) : null}
    </Modal>
  );
}

function IssueFormBody({
  isEdit,
  initialIssue,
  onClose,
  onSubmitIssue,
}: {
  isEdit: boolean;
  initialIssue?: Issue;
  onClose: () => void;
  onSubmitIssue: (payload: IssuePayload) => Promise<void>;
}) {
  const [submitError, setSubmitError] = useState<string | null>(null);
  const form = useZodForm(issueFormSchema, { defaultValues: defaultValuesFor(initialIssue) });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (values) => {
    setSubmitError(null);
    try {
      await onSubmitIssue({
        title: values.title,
        description: values.description,
        priority: values.priority,
        taskId: values.taskId ? Number(values.taskId) : null,
      });
      onClose();
    } catch (error) {
      if (!applyFieldErrors(error, form.setError, ["title", "description", "priority", "taskId"])) {
        setSubmitError(errorMessage(error));
      }
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="issue-form">
      {submitError ? (
        <Alert tone="danger" data-testid="issue-form-error">
          {submitError}
        </Alert>
      ) : null}

      <Input
        label="Title"
        placeholder="Short summary of the blocker"
        error={errors.title?.message}
        data-testid="issue-title-input"
        {...form.register("title")}
      />

      <Textarea
        label="Description"
        placeholder="Describe what happened, what you expected, and any steps taken"
        rows={4}
        error={errors.description?.message}
        data-testid="issue-description-input"
        {...form.register("description")}
      />

      <div className="grid gap-4 sm:grid-cols-2">
        <Select
          label="Priority"
          options={PRIORITY_OPTIONS}
          error={errors.priority?.message}
          data-testid="issue-priority-select"
          {...form.register("priority")}
        />

        <Input
          label="Related task ID (optional)"
          inputMode="numeric"
          placeholder="e.g. 12"
          hint="Leave blank if not linked to a task."
          error={errors.taskId?.message}
          data-testid="issue-task-id-input"
          {...form.register("taskId")}
        />
      </div>

      <div className="mt-2 flex flex-wrap justify-end gap-2">
        <Button variant="secondary" onClick={onClose} disabled={isSubmitting} data-testid="issue-form-cancel">
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting} data-testid="issue-form-submit">
          {isEdit ? "Save changes" : "Raise issue"}
        </Button>
      </div>
    </form>
  );
}
