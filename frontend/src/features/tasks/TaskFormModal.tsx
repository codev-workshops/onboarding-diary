"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useCallback, useId, useMemo, useState } from "react";
import { Alert, Button, Input, Modal, Select, Textarea } from "@/components/ui";
import { applyFieldErrors, errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import {
  TASK_CATEGORIES,
  TASK_CATEGORY_LABELS,
  createTask,
  updateTask,
  type RecruitOption,
  type TaskResponse,
} from "./api";
import { createTaskFormSchema, type TaskFormValues } from "./schemas";

export type TaskFormModalProps = {
  open: boolean;
  task: TaskResponse | null;
  isManagerOrAdmin: boolean;
  recruits: RecruitOption[];
  onClose: () => void;
  onSuccess: (message: string) => void;
};

const CATEGORY_OPTIONS = TASK_CATEGORIES.map((category) => ({
  value: category,
  label: TASK_CATEGORY_LABELS[category],
}));

function defaultValuesFor(task: TaskResponse | null): TaskFormValues {
  return {
    recruitId: task ? String(task.recruitId) : "",
    title: task?.title ?? "",
    description: task?.description ?? "",
    category: task?.category ?? "ORIENTATION",
    dueDate: task?.dueDate ?? "",
  };
}

export function TaskFormModal(props: TaskFormModalProps) {
  if (!props.open) return null;
  return <TaskFormModalContent key={props.task?.id ?? "new"} {...props} />;
}

function TaskFormModalContent({ open, task, isManagerOrAdmin, recruits, onClose, onSuccess }: TaskFormModalProps) {
  const formId = useId();
  const queryClient = useQueryClient();
  const [serverError, setServerError] = useState<string | null>(null);
  const isEditing = task !== null;
  const requireRecruit = !isEditing && isManagerOrAdmin;

  const schema = useMemo(() => createTaskFormSchema(requireRecruit), [requireRecruit]);
  const form = useZodForm(schema, { defaultValues: defaultValuesFor(task) });
  const { errors } = form.formState;

  const handleClose = useCallback(() => {
    setServerError(null);
    onClose();
  }, [onClose]);

  const mutation = useMutation({
    mutationFn: async (values: TaskFormValues) => {
      const payload = {
        title: values.title.trim(),
        description: values.description.trim() ? values.description.trim() : null,
        category: values.category,
        dueDate: values.dueDate || null,
      };
      if (task) {
        return updateTask(task.id, payload);
      }
      return createTask({
        ...payload,
        ...(requireRecruit ? { recruitId: Number(values.recruitId) } : {}),
      });
    },
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ["tasks"] }),
        queryClient.invalidateQueries({ queryKey: ["dashboard"] }),
      ]);
      onSuccess(isEditing ? "Task updated." : "Task created.");
      handleClose();
    },
    onError: (error) => {
      const applied = applyFieldErrors(error, form.setError, [
        "recruitId",
        "title",
        "description",
        "category",
        "dueDate",
      ]);
      if (!applied) {
        setServerError(errorMessage(error));
      }
    },
  });

  const onSubmit = form.handleSubmit((values) => {
    setServerError(null);
    mutation.mutate(values);
  });

  const recruitOptions = recruits.map((recruit) => ({
    value: String(recruit.id),
    label: recruit.fullName,
  }));

  return (
    <Modal
      open={open}
      title={isEditing ? "Edit task" : "New task"}
      onClose={handleClose}
      data-testid="task-form-modal"
      footer={
        <>
          <Button
            variant="secondary"
            onClick={handleClose}
            disabled={mutation.isPending}
            data-testid="task-form-cancel"
          >
            Cancel
          </Button>
          <Button type="submit" form={formId} loading={mutation.isPending} data-testid="task-form-submit">
            {isEditing ? "Save changes" : "Create task"}
          </Button>
        </>
      }
    >
      <form
        id={formId}
        onSubmit={onSubmit}
        noValidate
        className="flex max-h-[60vh] flex-col gap-4 overflow-y-auto px-0.5"
        data-testid="task-form"
      >
        {serverError ? (
          <Alert tone="danger" data-testid="task-form-error">
            {serverError}
          </Alert>
        ) : null}

        {requireRecruit ? (
          <Select
            label="Recruit"
            placeholder="Select a recruit"
            options={recruitOptions}
            error={errors.recruitId?.message}
            data-testid="task-form-recruit"
            {...form.register("recruitId")}
          />
        ) : null}

        <Input
          label="Title"
          maxLength={200}
          error={errors.title?.message}
          data-testid="task-form-title"
          {...form.register("title")}
        />

        <Select
          label="Category"
          options={CATEGORY_OPTIONS}
          error={errors.category?.message}
          data-testid="task-form-category"
          {...form.register("category")}
        />

        <Input
          label="Due date"
          type="date"
          error={errors.dueDate?.message}
          data-testid="task-form-due-date"
          {...form.register("dueDate")}
        />

        <Textarea
          label="Description"
          rows={3}
          maxLength={4000}
          error={errors.description?.message}
          data-testid="task-form-description"
          {...form.register("description")}
        />
      </form>
    </Modal>
  );
}
