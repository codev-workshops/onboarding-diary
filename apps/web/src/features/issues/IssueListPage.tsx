import { ISSUE_SORT_LABELS, type Issue } from '@onboarding-diary/shared';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import {
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Pencil,
  Plus,
  SlidersHorizontal,
  Trash2,
} from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { FilterChips } from '../../components/ui/FilterChips';
import { optionsFrom } from '../../components/ui/options';
import { SelectField } from '../../components/ui/SelectField';
import { Spinner } from '../../components/ui/Spinner';
import { TextField } from '../../components/ui/TextField';
import { ApiError } from '../../lib/api';
import { issueKeys, listIssues } from '../../lib/issues-api';
import { PageHeader } from '../../pages/PageHeader';
import { errorMessage, formatDate } from '../tasks/task-format';
import { ISSUE_STATUS_OPTIONS, SEVERITY_OPTIONS } from './issue-format';
import { useEntryScope } from '../entries/entry-scope';
import { DeleteIssueDialog, IssueStatusBadge, ResolveIssueDialog, SeverityBadge } from './issue-ui';

const FILTER_KEYS = ['from', 'to', 'status', 'severity'] as const;
const QUERY_KEYS = [...FILTER_KEYS, 'sort', 'page'] as const;
const SORT_OPTIONS = optionsFrom(ISSUE_SORT_LABELS);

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
  const list = (key: string) => value(key).split(',').filter(Boolean);
  return (
    <>
      <FilterChips
        label="Status"
        options={ISSUE_STATUS_OPTIONS}
        value={list('status')}
        onChange={(next) => onChange('status', next.join(','))}
      />
      <FilterChips
        label="Severity"
        options={SEVERITY_OPTIONS}
        value={list('severity')}
        onChange={(next) => onChange('severity', next.join(','))}
      />
      <div className="grid gap-3 sm:grid-cols-3">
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
          label="Sort by"
          options={SORT_OPTIONS}
          value={value('sort') || 'date:desc'}
          onChange={(e) => onChange('sort', e.target.value === 'date:desc' ? '' : e.target.value)}
        />
      </div>
    </>
  );
}

function RowActions({
  issue,
  listState,
  onResolve,
  onDelete,
}: {
  issue: Issue;
  listState: { listSearch: string };
  onResolve: () => void;
  onDelete: () => void;
}) {
  return (
    <div className="flex items-center gap-1">
      {issue.status !== 'RESOLVED' && (
        <Button
          variant="ghost"
          className="px-3"
          aria-label={`Resolve ${issue.title}`}
          onClick={onResolve}
        >
          <CheckCircle2 aria-hidden="true" className="size-4 text-emerald-600" />
          Resolve
        </Button>
      )}
      <Link
        to={`/issues/${issue.id}/edit`}
        state={listState}
        aria-label={`Edit ${issue.title}`}
        className={buttonClasses('ghost', 'px-3')}
      >
        <Pencil aria-hidden="true" className="size-4" />
      </Link>
      <Button
        variant="ghost"
        className="px-3"
        aria-label={`Delete ${issue.title}`}
        onClick={onDelete}
      >
        <Trash2 aria-hidden="true" className="size-4 text-red-600" />
      </Button>
    </div>
  );
}

export function IssueListPage() {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [resolving, setResolving] = useState<Issue | null>(null);
  const [deleting, setDeleting] = useState<Issue | null>(null);
  const scope = useEntryScope();
  const query = scope.withOwner(apiQuery(params));
  const { data, isPending, isError, error, isFetching, isPlaceholderData } = useQuery({
    queryKey: issueKeys.list(query),
    queryFn: () => listIssues(query),
    placeholderData: keepPreviousData,
  });

  // e.g. after deleting the only issue on the last page: go to the new last page.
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
  const listState = { listSearch: location.search };
  const actions = (issue: Issue) => (
    <RowActions
      issue={issue}
      listState={listState}
      onResolve={() => setResolving(issue)}
      onDelete={() => setDeleting(issue)}
    />
  );

  let content;
  if (isPending || pageTooHigh) {
    content = (
      <div role="status" className="flex justify-center p-10 text-slate-500">
        <Spinner className="size-6" />
        <span className="sr-only">Loading issues…</span>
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
            ? 'No issues match these filters.'
            : scope.readOnly
              ? 'No issues logged.'
              : 'No issues logged. Nice!'}
        </p>
        {activeFilters > 0 && (
          <Button variant="secondary" className="mt-4" onClick={clearFilters}>
            Clear filters
          </Button>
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
            <thead className="border-b border-slate-200 bg-slate-50 text-xs text-slate-600 uppercase">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">
                  Date
                </th>
                <th scope="col" className="px-4 py-3 font-medium">
                  Title
                </th>
                <th scope="col" className="px-4 py-3 font-medium">
                  Severity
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
              {data.data.map((issue) => (
                <tr key={issue.id}>
                  <td className="px-4 py-2 whitespace-nowrap text-slate-600">
                    {formatDate(issue.date)}
                  </td>
                  <td className="px-4 py-2">
                    <Link
                      to={scope.path(`/issues/${issue.id}`)}
                      state={listState}
                      className="font-medium text-slate-900 hover:underline"
                    >
                      {issue.title}
                    </Link>
                  </td>
                  <td className="px-4 py-2">
                    <SeverityBadge severity={issue.severity} />
                  </td>
                  <td className="px-4 py-2">
                    <IssueStatusBadge status={issue.status} />
                  </td>
                  {!scope.readOnly && (
                    <td className="px-2 py-2">
                      <div className="flex justify-end">{actions(issue)}</div>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <ul aria-label="Issues" className="flex flex-col gap-3 pb-16 sm:pb-0 md:hidden">
          {data.data.map((issue) => (
            <li key={issue.id} className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
              <div className="flex items-start justify-between gap-2">
                <Link
                  to={scope.path(`/issues/${issue.id}`)}
                  state={listState}
                  className="font-medium text-slate-900 hover:underline"
                >
                  {issue.title}
                </Link>
                <SeverityBadge severity={issue.severity} />
              </div>
              <p className="mt-1 flex items-center gap-2 text-sm text-slate-600">
                {formatDate(issue.date)} <IssueStatusBadge status={issue.status} />
              </p>
              {!scope.readOnly && <div className="mt-2 flex justify-end">{actions(issue)}</div>}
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
          <PageHeader title="Issues" description="Blockers and problems you ran into." />
          <div className="hidden sm:block">
            <Link
              to="/issues/new"
              state={listState}
              className={buttonClasses('primary', 'shrink-0')}
            >
              <Plus aria-hidden="true" className="size-4" />
              Log issue
            </Link>
          </div>
        </div>
      )}
      <section aria-label="Filters" className="mb-4">
        <div className="hidden flex-col gap-4 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200 sm:flex">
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
          to="/issues/new"
          state={listState}
          aria-label="Log issue"
          className="fixed right-4 bottom-20 z-20 flex size-14 items-center justify-center rounded-full bg-indigo-600 text-white shadow-lg hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 sm:hidden"
        >
          <Plus aria-hidden="true" className="size-6" />
        </Link>
      )}

      {filtersOpen && (
        <Dialog title="Filter issues" variant="sheet" onClose={() => setFiltersOpen(false)}>
          <div className="flex flex-col gap-4">
            <FilterFields params={params} onChange={setFilter} />
            <Button onClick={() => setFiltersOpen(false)}>Show results</Button>
          </div>
        </Dialog>
      )}
      {resolving && <ResolveIssueDialog issue={resolving} onClose={() => setResolving(null)} />}
      {deleting && <DeleteIssueDialog issue={deleting} onClose={() => setDeleting(null)} />}
    </>
  );
}
