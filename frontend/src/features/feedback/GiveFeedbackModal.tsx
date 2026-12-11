"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useCallback, useId, useMemo, useState } from "react";
import { Alert, Button, Modal, Select, Spinner, Textarea, type SelectOption } from "@/components/ui";
import type { UserProfile } from "@/features/auth/useAuth";
import { applyFieldErrors, errorMessage } from "@/lib/api/errors";
import { useZodForm } from "@/lib/forms/useZodForm";
import { createFeedback, listTeamRecruits, type FeedbackItem } from "./api";
import { createFeedbackSchema, FEEDBACK_BODY_MAX_LENGTH } from "./schemas";

const RATING_OPTIONS: SelectOption[] = [
  { value: "5", label: "5 — Excellent" },
  { value: "4", label: "4 — Good" },
  { value: "3", label: "3 — Satisfactory" },
  { value: "2", label: "2 — Needs improvement" },
  { value: "1", label: "1 — Poor" },
];

type GiveFeedbackModalProps = {
  open: boolean;
  user: UserProfile;
  onClose: () => void;
  onCreated: (item: FeedbackItem) => void;
};

export function GiveFeedbackModal({ open, user, onClose, onCreated }: GiveFeedbackModalProps) {
  const queryClient = useQueryClient();
  const [submitError, setSubmitError] = useState<string | null>(null);
  const anonymousCheckboxId = useId();
  const anonymousHintId = useId();

  const isManager = user.role === "MANAGER";
  const isRecruit = user.role === "RECRUIT";
  const recruitDefaultRecipient = isRecruit && user.managerId ? String(user.managerId) : "";

  const recruitsQuery = useQuery({
    queryKey: ["feedback-team-recruits", user.id],
    queryFn: listTeamRecruits,
    enabled: open && isManager,
  });

  const recipientOptions = useMemo<SelectOption[]>(() => {
    if (isRecruit) {
      if (!user.managerId) return [];
      return [{ value: String(user.managerId), label: user.managerName ?? `Manager #${user.managerId}` }];
    }
    return (recruitsQuery.data?.items ?? []).map((recruit) => ({
      value: String(recruit.id),
      label: recruit.fullName,
    }));
  }, [isRecruit, recruitsQuery.data?.items, user.managerId, user.managerName]);

  const defaultValues = useMemo(
    () => ({
      recipientId: recruitDefaultRecipient,
      rating: "",
      body: "",
      anonymous: false,
    }),
    [recruitDefaultRecipient],
  );

  const form = useZodForm(createFeedbackSchema, { defaultValues });

  const { reset } = form;

  const handleClose = useCallback(() => {
    setSubmitError(null);
    reset(defaultValues);
    onClose();
  }, [defaultValues, onClose, reset]);

  const mutation = useMutation({
    mutationFn: createFeedback,
    onSuccess: (created) => {
      queryClient.invalidateQueries({ queryKey: ["feedback"] });
      setSubmitError(null);
      form.reset(defaultValues);
      onCreated(created);
      onClose();
    },
    onError: (error) => {
      if (!applyFieldErrors(error, form.setError, ["recipientId", "rating", "body", "anonymous"])) {
        setSubmitError(errorMessage(error));
      }
    },
  });

  const onSubmit = form.handleSubmit(async (values) => {
    setSubmitError(null);
    await mutation.mutateAsync({
      recipientId: Number(values.recipientId),
      rating: values.rating ? Number(values.rating) : null,
      body: values.body.trim(),
      anonymous: isRecruit ? values.anonymous : false,
    });
  });

  const noManagerAssigned = isRecruit && !user.managerId;
  const noTeamRecruits =
    isManager && !recruitsQuery.isLoading && !recruitsQuery.isError && recipientOptions.length === 0;
  const disableSubmit =
    noManagerAssigned || noTeamRecruits || (isManager && (recruitsQuery.isLoading || recruitsQuery.isError));

  const { errors } = form.formState;

  return (
    <Modal
      open={open}
      title="Give feedback"
      onClose={handleClose}
      data-testid="give-feedback-modal"
      footer={
        <>
          <Button variant="secondary" onClick={handleClose} data-testid="give-feedback-cancel">
            Cancel
          </Button>
          <Button
            type="submit"
            form="give-feedback-form"
            loading={mutation.isPending}
            disabled={disableSubmit}
            data-testid="give-feedback-submit"
          >
            Submit feedback
          </Button>
        </>
      }
    >
      <form
        id="give-feedback-form"
        onSubmit={onSubmit}
        noValidate
        className="flex max-h-[60vh] flex-col gap-4 overflow-y-auto pr-1"
        data-testid="give-feedback-form"
      >
        {submitError ? (
          <Alert tone="danger" data-testid="give-feedback-error">
            {submitError}
          </Alert>
        ) : null}

        {noManagerAssigned ? (
          <Alert tone="warning" data-testid="give-feedback-no-manager">
            You do not have an assigned manager yet. Ask an administrator to assign one before submitting feedback.
          </Alert>
        ) : null}

        {isManager && recruitsQuery.isLoading ? (
          <div className="py-2">
            <Spinner label="Loading team recruits…" showLabel data-testid="give-feedback-recruits-loading" />
          </div>
        ) : null}

        {isManager && recruitsQuery.isError ? (
          <Alert tone="danger" title="Could not load your team" data-testid="give-feedback-recruits-error">
            <div className="flex flex-col gap-2">
              <span>{errorMessage(recruitsQuery.error)}</span>
              <Button
                variant="secondary"
                className="self-start"
                onClick={() => recruitsQuery.refetch()}
                data-testid="give-feedback-recruits-retry"
              >
                Retry
              </Button>
            </div>
          </Alert>
        ) : null}

        {noTeamRecruits ? (
          <Alert tone="warning" data-testid="give-feedback-no-recruits">
            No active recruits are currently assigned to you.
          </Alert>
        ) : null}

        {!noManagerAssigned && !(isManager && (recruitsQuery.isLoading || recruitsQuery.isError || noTeamRecruits)) ? (
          <Select
            label={isRecruit ? "Manager" : "Recruit"}
            placeholder={isManager ? "Select a recruit" : undefined}
            options={recipientOptions}
            error={errors.recipientId?.message}
            hint={isRecruit ? "Feedback goes directly to your assigned manager." : "Choose one of your team recruits."}
            data-testid="give-feedback-recipient"
            {...form.register("recipientId")}
          />
        ) : null}

        <Select
          label="Rating (optional)"
          placeholder="No rating"
          options={RATING_OPTIONS}
          error={errors.rating?.message}
          data-testid="give-feedback-rating"
          {...form.register("rating")}
        />

        <Textarea
          label="Feedback"
          rows={5}
          placeholder="Write constructive feedback…"
          hint={`Up to ${FEEDBACK_BODY_MAX_LENGTH.toLocaleString()} characters. Feedback cannot be edited after submission.`}
          error={errors.body?.message}
          data-testid="give-feedback-body"
          {...form.register("body")}
        />

        {isRecruit ? (
          <div className="rounded-control border-border bg-neutral-soft flex flex-col gap-1.5 border p-3">
            <label
              htmlFor={anonymousCheckboxId}
              className="inline-flex cursor-pointer items-center gap-2.5 text-sm font-medium"
            >
              <input
                id={anonymousCheckboxId}
                type="checkbox"
                aria-describedby={anonymousHintId}
                className="accent-primary focus-visible:outline-primary size-4 rounded focus-visible:outline-2 focus-visible:outline-offset-2"
                data-testid="feedback-anonymous-checkbox"
                {...form.register("anonymous")}
              />
              <span>Submit anonymously</span>
            </label>
            <p id={anonymousHintId} className="text-muted text-xs" data-testid="feedback-anonymous-hint">
              Managers only see anonymous feedback in an aggregated summary for groups of 3 or more recruits.
            </p>
            {errors.anonymous?.message ? (
              <p role="alert" className="text-danger text-xs" data-testid="feedback-anonymous-error">
                {errors.anonymous.message}
              </p>
            ) : null}
          </div>
        ) : null}
      </form>
    </Modal>
  );
}
