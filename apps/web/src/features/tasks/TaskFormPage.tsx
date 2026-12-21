import { zodResolver } from '@hookform/resolvers/zod';
import {
  earliestEntryDate,
  type Task,
  TASK_DESCRIPTION_MAX,
  TASK_TITLE_MAX,
  type UpdateTaskRequest,
} from '@onboarding-diary/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useCurrentUser } from '../../auth/auth-context';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { FormAlert } from '../../components/ui/FormAlert';
import { SelectField } from '../../components/ui/SelectField';
import { TextAreaField } from '../../components/ui/TextAreaField';
import { TextField } from '../../components/ui/TextField';
import { localTodayIso } from '../../lib/dates';
import { applyServerErrors } from '../../lib/form-errors';
import { taskFormFor } from '../../lib/form-schemas';
import { createTask, getTask, taskKeys, updateTask } from '../../lib/tasks-api';
import { useUnsavedChangesPrompt } from '../../lib/use-unsaved-changes';
import { PageHeader } from '../../pages/PageHeader';
import { TaskLoadState } from './TaskLoadState';
import { CATEGORY_OPTIONS, PRIORITY_OPTIONS, STATUS_OPTIONS, useListPath } from './task-format';

const FIELDS = ['date', 'title', 'description', 'category', 'status', 'priority'] as const;

function TaskForm({ task }: { task?: Task }) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const listPath = useListPath();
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
    resolver: useMemo(() => zodResolver(taskFormFor(earliest, task?.date)), [earliest, task?.date]),
    defaultValues: {
      date: task?.date ?? today,
      title: task?.title ?? '',
      description: task?.description ?? '',
      category: task?.category ?? '',
      status: task?.status ?? 'TODO',
      priority: task?.priority ?? 'MEDIUM',
    },
  });
  const [title, description] = useWatch({ control, name: ['title', 'description'] });
  useUnsavedChangesPrompt(isDirty && !savedTo);

  useEffect(() => {
    if (savedTo) navigate(savedTo);
  }, [savedTo, navigate]);

  const mutation = useMutation({
    mutationFn: (values: Parameters<typeof createTask>[0]) => {
      if (!task) return createTask(values);
      // Only changed fields, so an older tab can't revert edits saved elsewhere.
      const changes = Object.fromEntries(
        Object.entries(values).filter(([field]) => dirtyFields[field as keyof typeof values]),
      ) as UpdateTaskRequest;
      return updateTask(task.id, changes);
    },
    // Invalidate rather than write the result into the cache: a save that finishes after
    // logout cleared the cache must not leave this recruit's task there for the next user.
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: taskKeys.all });
      toast.success(task ? 'Task saved' : 'Task added');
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
      <PageHeader title={task ? 'Edit task' : 'New task'} />
      <Card>
        <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
          <FormAlert message={formError} />
          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              label="Date"
              type="date"
              min={earliest}
              max={today}
              error={errors.date?.message}
              {...register('date')}
            />
            <SelectField
              label="Category"
              emptyOption="Select a category"
              options={CATEGORY_OPTIONS}
              error={errors.category?.message}
              {...register('category')}
            />
          </div>
          <TextField
            label="Title"
            maxLength={TASK_TITLE_MAX}
            hint={`${title.length} / ${TASK_TITLE_MAX}`}
            error={errors.title?.message}
            {...register('title')}
          />
          <TextAreaField
            label="Description (optional)"
            maxLength={TASK_DESCRIPTION_MAX}
            length={description?.length ?? 0}
            error={errors.description?.message}
            {...register('description')}
          />
          <div className="grid gap-4 sm:grid-cols-2">
            <SelectField
              label="Status"
              options={STATUS_OPTIONS}
              error={errors.status?.message}
              {...register('status')}
            />
            <SelectField
              label="Priority"
              options={PRIORITY_OPTIONS}
              error={errors.priority?.message}
              {...register('priority')}
            />
          </div>
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Link to={listPath} className={buttonClasses('secondary')}>
              Cancel
            </Link>
            <Button
              type="submit"
              isLoading={mutation.isPending || !!savedTo}
              disabled={!!task && !isDirty}
            >
              {task ? 'Save changes' : 'Add task'}
            </Button>
          </div>
        </form>
      </Card>
    </>
  );
}

function EditTask({ id }: { id: string }) {
  const query = useQuery({ queryKey: taskKeys.detail(id), queryFn: () => getTask(id) });
  return query.isSuccess ? <TaskForm task={query.data} /> : <TaskLoadState query={query} />;
}

export function TaskFormPage() {
  const { id } = useParams();
  return id ? <EditTask key={id} id={id} /> : <TaskForm />;
}
