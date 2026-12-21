import { zodResolver } from '@hookform/resolvers/zod';
import {
  CreateFeedbackRequest,
  earliestEntryDate,
  EntryDate,
  type Feedback,
  FEEDBACK_DETAILS_MAX,
  FEEDBACK_SUBJECT_MAX,
  FEEDBACK_TYPE_LABELS,
  FeedbackType,
  type IsoDate,
  type UpdateFeedbackRequest,
} from '@onboarding-diary/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { z } from 'zod';
import { useCurrentUser } from '../../auth/auth-context';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { FormAlert } from '../../components/ui/FormAlert';
import { SegmentedControl } from '../../components/ui/SegmentedControl';
import { TextAreaField } from '../../components/ui/TextAreaField';
import { TextField } from '../../components/ui/TextField';
import { localTodayIso } from '../../lib/dates';
import { createFeedback, feedbackKeys, getFeedback, updateFeedback } from '../../lib/feedback-api';
import { applyServerErrors } from '../../lib/form-errors';
import { useUnsavedChangesPrompt } from '../../lib/use-unsaved-changes';
import { PageHeader } from '../../pages/PageHeader';
import { EntryLoadState } from '../entries/EntryList';
import { useEntryListPath } from '../entries/entry-list';

const FIELDS = ['date', 'subject', 'type', 'details'] as const;

/** Selected segment colours match the list's type chips. */
const TYPE_OPTIONS = [
  {
    value: 'POSITIVE',
    label: FEEDBACK_TYPE_LABELS.POSITIVE,
    checkedClassName: 'has-[:checked]:bg-emerald-600',
  },
  {
    value: 'SUGGESTION',
    label: FEEDBACK_TYPE_LABELS.SUGGESTION,
    checkedClassName: 'has-[:checked]:bg-sky-600',
  },
  {
    value: 'CONCERN',
    label: FEEDBACK_TYPE_LABELS.CONCERN,
    checkedClassName: 'has-[:checked]:bg-amber-600',
  },
] satisfies Array<{ value: FeedbackType; label: string; checkedClassName: string }>;

/** As for tasks: the owner's earliest entry date applies, but a saved date stays valid. */
function feedbackFormFor(earliestDate: IsoDate, savedDate?: IsoDate) {
  return CreateFeedbackRequest.extend({
    date: EntryDate.refine(
      (d) => d === savedDate || d >= earliestDate,
      `Must be on or after ${earliestDate}`,
    ),
    type: z.string().pipe(z.enum(FeedbackType.options, { error: 'Choose a type' })),
  });
}

function FeedbackForm({ feedback }: { feedback?: Feedback }) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const listPath = useEntryListPath('/feedback');
  const [formError, setFormError] = useState<string | null>(null);
  const [savedTo, setSavedTo] = useState<string | null>(null);
  const today = localTodayIso();
  const earliest = earliestEntryDate(user.startDate);
  const {
    register,
    handleSubmit,
    setError,
    control,
    formState: { errors, isDirty, dirtyFields },
  } = useForm({
    resolver: useMemo(
      () => zodResolver(feedbackFormFor(earliest, feedback?.date)),
      [earliest, feedback?.date],
    ),
    defaultValues: {
      date: feedback?.date ?? today,
      subject: feedback?.subject ?? '',
      type: feedback?.type ?? '',
      details: feedback?.details ?? '',
    },
  });
  const [subject, details] = useWatch({ control, name: ['subject', 'details'] });
  useUnsavedChangesPrompt(isDirty && !savedTo);

  useEffect(() => {
    if (savedTo) navigate(savedTo);
  }, [savedTo, navigate]);

  const mutation = useMutation({
    mutationFn: (values: CreateFeedbackRequest) => {
      if (!feedback) return createFeedback(values);
      const changes = Object.fromEntries(
        Object.entries(values).filter(([field]) => dirtyFields[field as keyof typeof values]),
      ) as UpdateFeedbackRequest;
      return updateFeedback(feedback.id, changes);
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: feedbackKeys.all });
      toast.success(feedback ? 'Feedback saved' : 'Feedback added');
      setSavedTo(listPath);
    },
    onError: (error) => setFormError(applyServerErrors(error, setError, FIELDS)),
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    return mutation.mutateAsync(values).catch(() => undefined);
  });

  return (
    <>
      <PageHeader title={feedback ? 'Edit feedback' : 'Add feedback'} />
      <Card>
        <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
          <FormAlert message={formError} />
          <TextField
            label="Date"
            type="date"
            min={earliest}
            max={today}
            className="sm:max-w-xs"
            error={errors.date?.message}
            {...register('date')}
          />
          <TextField
            label="Subject"
            maxLength={FEEDBACK_SUBJECT_MAX}
            hint={`${subject.length} / ${FEEDBACK_SUBJECT_MAX}`}
            error={errors.subject?.message}
            {...register('subject')}
          />
          <SegmentedControl
            label="Type"
            options={TYPE_OPTIONS}
            error={errors.type?.message}
            {...register('type')}
          />
          <TextAreaField
            label="Details"
            maxLength={FEEDBACK_DETAILS_MAX}
            length={details.length}
            error={errors.details?.message}
            {...register('details')}
          />
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Link to={listPath} className={buttonClasses('secondary')}>
              Cancel
            </Link>
            <Button
              type="submit"
              isLoading={mutation.isPending || !!savedTo}
              disabled={!!feedback && !isDirty}
            >
              {feedback ? 'Save changes' : 'Add feedback'}
            </Button>
          </div>
        </form>
      </Card>
    </>
  );
}

function EditFeedback({ id }: { id: string }) {
  const query = useQuery({ queryKey: feedbackKeys.detail(id), queryFn: () => getFeedback(id) });
  return query.isSuccess ? (
    <FeedbackForm feedback={query.data} />
  ) : (
    <EntryLoadState
      query={query}
      noun="Feedback"
      listPath="/feedback"
      listLabel="Back to feedback"
    />
  );
}

export function FeedbackFormPage() {
  const { id } = useParams();
  return id ? <EditFeedback key={id} id={id} /> : <FeedbackForm />;
}
