import { zodResolver } from '@hookform/resolvers/zod';
import {
  CreateNoteRequest,
  earliestEntryDate,
  EntryDate,
  type IsoDate,
  type Note,
  NOTE_CONTENT_MAX,
  NOTE_TITLE_MAX,
  type UpdateNoteRequest,
} from '@onboarding-diary/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { type FormEvent, useEffect, useMemo, useRef, useState } from 'react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useCurrentUser } from '../../auth/auth-context';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { FormAlert } from '../../components/ui/FormAlert';
import { TextField } from '../../components/ui/TextField';
import { localTodayIso } from '../../lib/dates';
import { applyServerErrors } from '../../lib/form-errors';
import { createNote, getNote, noteKeys, updateNote } from '../../lib/notes-api';
import { useUnsavedChangesPrompt } from '../../lib/use-unsaved-changes';
import { PageHeader } from '../../pages/PageHeader';
import { EntryLoadState } from '../entries/EntryList';
import { useEntryListPath } from '../entries/entry-list';
import { MarkdownEditor } from './MarkdownEditor';
import {
  clearNoteDraft,
  type NoteDraft,
  noteDraftKey,
  type NoteDraftValues,
  readNoteDraft,
  writeNoteDraft,
} from './note-draft';
import { TagInput } from './TagInput';

const FIELDS = ['date', 'title', 'content', 'tags'] as const;

/** As for tasks: the owner's earliest entry date applies, but a saved date stays valid. */
function noteFormFor(earliestDate: IsoDate, savedDate?: IsoDate) {
  return CreateNoteRequest.extend({
    date: EntryDate.refine(
      (d) => d === savedDate || d >= earliestDate,
      `Must be on or after ${earliestDate}`,
    ),
  });
}

const sameValue = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b);

/** A draft worth offering: same version of the note, and different from what's saved. */
function usableDraft(key: string, saved: NoteDraftValues, note?: Note): NoteDraft | null {
  const draft = readNoteDraft(key);
  if (!draft || draft.baseUpdatedAt !== (note?.updatedAt ?? null)) return null;
  return sameValue(draft.values, saved) ? null : draft;
}

function NoteForm({ note }: { note?: Note }) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const listPath = useEntryListPath('/notes');
  const [formError, setFormError] = useState<string | null>(null);
  const [savedTo, setSavedTo] = useState<string | null>(null);
  const today = localTodayIso();
  const earliest = earliestEntryDate(user.startDate);
  const draftKey = noteDraftKey(user.id, note?.id);
  const [saved] = useState<NoteDraftValues>(() => ({
    date: note?.date ?? today,
    title: note?.title ?? '',
    content: note?.content ?? '',
    tags: note?.tags ?? [],
  }));
  const [draft] = useState(() => usableDraft(draftKey, saved, note));
  const [restoredAt, setRestoredAt] = useState(draft?.savedAt ?? null);
  // Set once the save succeeds, so a late autosave can't bring the cleared draft back.
  const savedRef = useRef(false);
  const {
    register,
    handleSubmit,
    setError,
    control,
    reset,
    formState: { errors, isDirty },
  } = useForm({
    resolver: useMemo(() => zodResolver(noteFormFor(earliest, note?.date)), [earliest, note?.date]),
    defaultValues: saved,
  });
  const values = useWatch({ control });
  useUnsavedChangesPrompt(isDirty && !savedTo);

  useEffect(() => {
    // Against the saved values, so the form counts as changed and "Save" is enabled.
    if (draft) reset(draft.values, { keepDefaultValues: true });
  }, [draft, reset]);

  // When this tab last stored a draft, so undoing every edit removes that draft but not
  // one another tab has written since.
  const draftSavedAt = useRef<string | null>(null);
  useEffect(() => {
    if (savedTo || savedRef.current) return;
    if (!isDirty) {
      if (draftSavedAt.current && readNoteDraft(draftKey)?.savedAt === draftSavedAt.current)
        clearNoteDraft(draftKey);
      draftSavedAt.current = null;
      return;
    }
    const savedAt = new Date().toISOString();
    draftSavedAt.current = savedAt;
    writeNoteDraft(draftKey, {
      values: {
        date: values.date ?? '',
        title: values.title ?? '',
        content: values.content ?? '',
        tags: (values.tags ?? []).filter((t): t is string => !!t),
      },
      savedAt,
      baseUpdatedAt: note?.updatedAt ?? null,
    });
  }, [values, isDirty, savedTo, draftKey, note?.updatedAt]);

  useEffect(() => {
    if (savedTo) navigate(savedTo);
  }, [savedTo, navigate]);

  const mutation = useMutation({
    mutationFn: (body: CreateNoteRequest) => {
      if (!note) return createNote(body);
      // Only fields changed since the form loaded, so edits saved elsewhere meanwhile survive.
      const changes = Object.fromEntries(
        Object.entries(body).filter(
          ([field, value]) => !sameValue(value, saved[field as keyof NoteDraftValues]),
        ),
      ) as UpdateNoteRequest;
      return updateNote(note.id, changes);
    },
    onSuccess: async () => {
      savedRef.current = true;
      clearNoteDraft(draftKey);
      await queryClient.invalidateQueries({ queryKey: noteKeys.all });
      toast.success(note ? 'Note saved' : 'Note added');
      setSavedTo(listPath);
    },
    onError: (error) => setFormError(applyServerErrors(error, setError, FIELDS)),
  });

  const submit = handleSubmit((body) => {
    setFormError(null);
    return mutation.mutateAsync(body).catch(() => undefined);
  });
  // Typed text the tag field couldn't turn into a chip; its error is shown there.
  const tagTextPending = useRef(false);
  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    if (!tagTextPending.current) return submit(event);
    event.preventDefault();
  };

  const discardDraft = () => {
    clearNoteDraft(draftKey);
    reset();
    setRestoredAt(null);
  };

  const tagErrors = errors.tags;
  const tagsError =
    tagErrors?.message ?? (Array.isArray(tagErrors) ? tagErrors.find(Boolean)?.message : undefined);

  return (
    <>
      <PageHeader title={note ? 'Edit note' : 'New note'} />
      <Card>
        <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
          {restoredAt && (
            <div
              role="status"
              className="flex flex-col gap-2 rounded-lg bg-sky-50 p-3 text-sm text-sky-900 ring-1 ring-sky-200 ring-inset sm:flex-row sm:items-center sm:justify-between"
            >
              <p>Restored your unsaved draft from {new Date(restoredAt).toLocaleString()}.</p>
              <Button variant="secondary" onClick={discardDraft}>
                Discard draft
              </Button>
            </div>
          )}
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
            label="Title"
            maxLength={NOTE_TITLE_MAX}
            hint={`${values.title?.length ?? 0} / ${NOTE_TITLE_MAX}`}
            error={errors.title?.message}
            {...register('title')}
          />
          <MarkdownEditor
            label="Content"
            content={values.content ?? ''}
            maxLength={NOTE_CONTENT_MAX}
            length={values.content?.length ?? 0}
            error={errors.content?.message}
            {...register('content')}
          />
          <Controller
            name="tags"
            control={control}
            render={({ field }) => (
              <TagInput
                label="Tags (optional)"
                value={field.value}
                onChange={field.onChange}
                onBlur={field.onBlur}
                onPendingTextChange={(pending) => (tagTextPending.current = pending)}
                error={tagsError}
              />
            )}
          />
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:items-center sm:justify-end">
            {isDirty && !savedTo && (
              <p className="text-xs text-slate-500 sm:mr-auto">Draft saved on this device.</p>
            )}
            <Link to={listPath} className={buttonClasses('secondary')}>
              Cancel
            </Link>
            <Button
              type="submit"
              isLoading={mutation.isPending || !!savedTo}
              disabled={!!note && !isDirty}
            >
              {note ? 'Save changes' : 'Add note'}
            </Button>
          </div>
        </form>
      </Card>
    </>
  );
}

function EditNote({ id }: { id: string }) {
  const query = useQuery({ queryKey: noteKeys.detail(id), queryFn: () => getNote(id) });
  return query.isSuccess ? (
    <NoteForm note={query.data} />
  ) : (
    <EntryLoadState query={query} noun="Note" listPath="/notes" listLabel="Back to notes" />
  );
}

export function NoteFormPage() {
  const { id } = useParams();
  return id ? <EditNote key={id} id={id} /> : <NoteForm />;
}
