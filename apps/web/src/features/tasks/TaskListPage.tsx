import { TASK_CATEGORY_LABELS, TASK_SORT_LABELS, type Task } from '@onboarding-diary/shared';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { ChevronLeft, ChevronRight, Pencil, Plus, SlidersHorizontal, Trash2 } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { optionsFrom } from '../../components/ui/options';
import { SelectField } from '../../components/ui/SelectField';
import { Spinner } from '../../components/ui/Spinner';
import { TextField } from '../../components/ui/TextField';
import { ApiError } from '../../lib/api';
import { listTasks, taskKeys } from '../../lib/tasks-api';
import { PageHeader } from '../../pages/PageHeader';
import {
  CATEGORY_OPTIONS,
  errorMessage,
  formatDate,
  PRIORITY_OPTIONS,
  STATUS_OPTIONS,
} from './task-format';
import { useEntryScope } from '../entries/entry-scope';
import { DeleteTaskDialog, PriorityBadge, StatusBadge, StatusSelect } from './task-ui';

const FILTER_KEYS = ['from', 'to', 'category', 'status', 'priority'] as const;
const QUERY_KEYS = [...FILTER_KEYS, 'sort', 'page'] as const;
const SORT_OPTIONS = optionsFrom(TASK_SORT_LABELS);

/** The list query sent to the API: only known, non-empty URL parameters, in a stable order. */
function apiQuery(params: URLSearchParams): string {
  const query = new URLSearchParams();
  for (const key of QUERY_KEYS) {
    const value = params.get(key);
    if (value) query.set(key, value);
  }
  return query.toString();
}

function FilterFields({
  params,
  onChange,
}: {
  params: URLSearchParams;
  onChange: (key: string, value: string) => void;
}) {
  const value = (key: string) => params.get(key) ?? '';
  return (
    <>
      <TextField
        label="From"
        type="date"
        value={value('from')}
        max={value('to') || undefined}
        onChange={(e) => onChange('from', e.target.value)}
      />
      <TextField
        label="To"
        type="date"
        value={value('to')}
        min={value('from') || undefined}
        onChange={(e) => onChange('to', e.target.value)}
      />
      <SelectField
        label="Category"
        emptyOption="All categories"
        options={CATEGORY_OPTIONS}
        value={value('category')}
        onChange={(e) => onChange('category', e.target.value)}
      />
      <SelectField
        label="Status"
        emptyOption="All statuses"
        options={STATUS_OPTIONS}
        value={value('status')}
        onChange={(e) => onChange('status', e.target.value)}
      />
      <SelectField
        label="Priority"
        emptyOption="All priorities"
        options={PRIORITY_OPTIONS}
        value={value('priority')}
        onChange={(e) => onChange('priority', e.target.value)}
      />
      <SelectField
        label="Sort by"
        options={SORT_OPTIONS}
        value={value('sort') || 'date:desc'}
        onChange={(e) => onChange('sort', e.target.value === 'date:desc' ? '' : e.target.value)}
      />
    </>
  );
}

function RowActions({
  task,
  listState,
  onDelete,
}: {
  task: Task;
  listState: { listSearch: string };
  onDelete: () => void;
}) {
  return (
    <div className="flex items-center gap-1">
      <Link
        to={`/tasks/${task.id}/edit`}
        state={listState}
        aria-label={`Edit ${task.title}`}
        className={buttonClasses('ghost', 'px-3')}
      >
        <Pencil aria-hidden="true" className="size-4" />
      </Link>
      <Button
        variant="ghost"
        className="px-3"
        aria-label={`Delete ${task.title}`}
        onClick={onDelete}
      >
        <Trash2 aria-hidden="true" className="size-4 text-red-600" />
      </Button>
    </div>
  );
}

export function TaskListPage() {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [deleting, setDeleting] = useState<Task | null>(null);
  const scope = useEntryScope();
  const query = scope.withOwner(apiQuery(params));
  const { data, isPending, isError, error, isFetching, isPlaceholderData } = useQuery({
    queryKey: taskKeys.list(query),
    queryFn: () => listTasks(query),
    placeholderData: keepPreviousData,
  });

  // e.g. after deleting the only task on the last page: go to the new last page.
  const lastPage = data ? Math.max(1, Math.ceil(data.total / data.pageSize)) : 1;
  const pageTooHigh = !!data && !isPlaceholderData && data.page > lastPage;
  useEffect(() => {
    if (!pageTooHigh) return;
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        if (lastPage > 1) next.set('page', String(lastPage));
        else next.delete('page');
        return next;
      },
      { replace: true },
    );
  }, [pageTooHigh, lastPage, setParams]);

  const activeFilters = FILTER_KEYS.filter((key) => params.get(key)).length;
  const update = (changes: Record<string, string>) =>
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        for (const [key, value] of Object.entries(changes)) {
          if (value) next.set(key, value);
          else next.delete(key);
        }
        return next;
      },
      { replace: true },
    );
  const setFilter = (key: string, value: string) => update({ [key]: value, page: '' });
  const clearFilters = () => setParams({}, { replace: true });
  const detailState = { listSearch: location.search };

  let content;
  if (isPending || pageTooHigh) {
    content = (
      <div role="status" className="flex justify-center p-10 text-slate-500">
        <Spinner className="size-6" />
        <span className="sr-only">Loading tasks…</span>
      </div>
    );
  } else if (isError) {
    const badFilters = error instanceof ApiError && error.code === 'VALIDATION_ERROR';
    content = (
      <Card>
        <p role="alert" className="text-sm text-red-700">
          {badFilters ? 'Some filters in the address are invalid.' : errorMessage(error)}
        </p>
        {badFilters && (
          <Button variant="secondary" className="mt-4" onClick={clearFilters}>
            Clear filters
          </Button>
        )}
      </Card>
    );
  } else if (data.total === 0) {
    content = (
      <Card>
        <p className="text-sm text-slate-600">
          {activeFilters
            ? 'No tasks match these filters.'
            : scope.readOnly
              ? 'No tasks yet.'
              : 'No tasks yet. Log your first one!'}
        </p>
        {activeFilters > 0 ? (
          <Button variant="secondary" className="mt-4" onClick={clearFilters}>
            Clear filters
          </Button>
        ) : (
          !scope.readOnly && (
            <Link to="/tasks/new" state={detailState} className={buttonClasses('primary', 'mt-4')}>
              New task
            </Link>
          )
        )}
      </Card>
    );
  } else {
    const first = (data.page - 1) * data.pageSize + 1;
    const last = first + data.data.length - 1;
    content = (
      <div aria-busy={isFetching || undefined}>
        <div className="hidden overflow-x-auto rounded-xl bg-white shadow-sm ring-1 ring-slate-200 md:block">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-600">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">
                  Date
                </th>
                <th scope="col" className="px-4 py-3 font-medium">
                  Title
                </th>
                <th scope="col" className="px-4 py-3 font-medium">
                  Category
                </th>
                <th scope="col" className="px-4 py-3 font-medium">
                  Priority
                </th>
                <th scope="col" className="px-4 py-3 font-medium">
                  Status
                </th>
                {!scope.readOnly && (
                  <th scope="col" className="px-4 py-3 font-medium">
                    <span className="sr-only">Actions</span>
                  </th>
                )}
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {data.data.map((task) => (
                <tr key={task.id}>
                  <td className="whitespace-nowrap px-4 py-2 text-slate-600">
                    {formatDate(task.date)}
                  </td>
                  <td className="px-4 py-2">
                    <Link
                      to={scope.path(`/tasks/${task.id}`)}
                      state={detailState}
                      className="font-medium text-slate-900 hover:underline"
                    >
                      {task.title}
                    </Link>
                  </td>
                  <td className="whitespace-nowrap px-4 py-2 text-slate-600">
                    {TASK_CATEGORY_LABELS[task.category]}
                  </td>
                  <td className="px-4 py-2">
                    <PriorityBadge priority={task.priority} />
                  </td>
                  <td className="px-4 py-2">
                    {scope.readOnly ? (
                      <StatusBadge status={task.status} />
                    ) : (
                      <StatusSelect task={task} />
                    )}
                  </td>
                  {!scope.readOnly && (
                    <td className="px-2 py-2">
                      <RowActions
                        task={task}
                        listState={detailState}
                        onDelete={() => setDeleting(task)}
                      />
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <ul aria-label="Tasks" className="flex flex-col gap-3 pb-16 sm:pb-0 md:hidden">
          {data.data.map((task) => (
            <li key={task.id} className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
              <div className="flex items-start justify-between gap-2">
                <Link
                  to={scope.path(`/tasks/${task.id}`)}
                  state={detailState}
                  className="font-medium text-slate-900 hover:underline"
                >
                  {task.title}
                </Link>
                <PriorityBadge priority={task.priority} />
              </div>
              <p className="mt-1 text-sm text-slate-600">
                {formatDate(task.date)} · {TASK_CATEGORY_LABELS[task.category]}
              </p>
              <div className="mt-3 flex items-center justify-between gap-2">
                {scope.readOnly ? (
                  <StatusBadge status={task.status} />
                ) : (
                  <StatusSelect task={task} className="flex-1" />
                )}
                {!scope.readOnly && (
                  <RowActions
                    task={task}
                    listState={detailState}
                    onDelete={() => setDeleting(task)}
                  />
                )}
              </div>
            </li>
          ))}
        </ul>

        <nav
          aria-label="Pagination"
          className="mt-4 flex items-center justify-between gap-2 text-sm text-slate-600"
        >
          <p>
            Showing {first}–{last} of {data.total}
          </p>
          <div className="flex gap-2">
            <Button
              variant="secondary"
              className="px-3"
              disabled={data.page <= 1}
              onClick={() => update({ page: data.page - 1 > 1 ? String(data.page - 1) : '' })}
            >
              <ChevronLeft aria-hidden="true" className="size-4" />
              Previous
            </Button>
            <Button
              variant="secondary"
              className="px-3"
              disabled={last >= data.total}
              onClick={() => update({ page: String(data.page + 1) })}
            >
              Next
              <ChevronRight aria-hidden="true" className="size-4" />
            </Button>
          </div>
        </nav>
      </div>
    );
  }

  return (
    <>
      {!scope.readOnly && (
        <div className="flex items-start justify-between gap-4">
          <PageHeader title="Tasks" description="What you worked on during onboarding." />
          <div className="hidden sm:block">
            <Link
              to="/tasks/new"
              state={detailState}
              className={buttonClasses('primary', 'shrink-0')}
            >
              <Plus aria-hidden="true" className="size-4" />
              New task
            </Link>
          </div>
        </div>
      )}
      <section aria-label="Filters" className="mb-4">
        <div className="hidden gap-3 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200 sm:grid sm:grid-cols-3 lg:grid-cols-6">
          <FilterFields params={params} onChange={setFilter} />
        </div>
        <div className="flex items-center gap-2 sm:mt-2">
          <Button variant="secondary" className="sm:hidden" onClick={() => setFiltersOpen(true)}>
            <SlidersHorizontal aria-hidden="true" className="size-4" />
            Filters{activeFilters > 0 && ` (${activeFilters})`}
          </Button>
          {activeFilters > 0 && (
            <Button variant="ghost" onClick={clearFilters}>
              Clear filters
            </Button>
          )}
        </div>
      </section>

      {content}

      {!scope.readOnly && (
        <Link
          to="/tasks/new"
          state={detailState}
          aria-label="New task"
          className="fixed right-4 bottom-20 z-20 flex size-14 items-center justify-center rounded-full bg-indigo-600 text-white shadow-lg hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 sm:hidden"
        >
          <Plus aria-hidden="true" className="size-6" />
        </Link>
      )}

      {filtersOpen && (
        <Dialog title="Filter tasks" variant="sheet" onClose={() => setFiltersOpen(false)}>
          <div className="flex flex-col gap-3">
            <FilterFields params={params} onChange={setFilter} />
            <Button onClick={() => setFiltersOpen(false)}>Show results</Button>
          </div>
        </Dialog>
      )}
      {deleting && <DeleteTaskDialog task={deleting} onClose={() => setDeleting(null)} />}
    </>
  );
}
