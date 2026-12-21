import type { UseQueryResult } from '@tanstack/react-query';
import { ChevronLeft, ChevronRight, Plus, SlidersHorizontal } from 'lucide-react';
import { type ReactNode, useState } from 'react';
import { Link } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { FullPageSpinner, Spinner } from '../../components/ui/Spinner';
import { ApiError } from '../../lib/api';
import { PageHeader } from '../../pages/PageHeader';
import { errorMessage } from '../tasks/task-format';
import type { useEntryList } from './entry-list';
import { useEntryScope } from './entry-scope';

type EntryList = ReturnType<typeof useEntryList>;

/** Page header with the "New" button, inline filters (a sheet on phones) and a floating "+". */
export function EntryListLayout({
  title,
  description,
  newLabel,
  newPath,
  list,
  filters,
  children,
}: {
  title: string;
  description: string;
  newLabel?: string;
  newPath?: string;
  list: EntryList;
  /** Rendered both inline (≥ 640 px) and in the mobile filter sheet. */
  filters: ReactNode;
  children: ReactNode;
}) {
  const [filtersOpen, setFiltersOpen] = useState(false);
  const scope = useEntryScope();
  const { activeFilters, clearFilters, detailState } = list;
  return (
    <>
      {!scope.readOnly && (
        <div className="flex items-start justify-between gap-4">
          <PageHeader title={title} description={description} />
          {newPath && (
            <div className="hidden sm:block">
              <Link
                to={newPath}
                state={detailState}
                className={buttonClasses('primary', 'shrink-0')}
              >
                <Plus aria-hidden="true" className="size-4" />
                {newLabel}
              </Link>
            </div>
          )}
        </div>
      )}
      <section aria-label="Filters" className="mb-4">
        <div className="hidden gap-3 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200 sm:grid sm:grid-cols-3 lg:grid-cols-5">
          {filters}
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

      {children}

      {newPath && !scope.readOnly && (
        <Link
          to={newPath}
          state={detailState}
          aria-label={newLabel}
          className="fixed right-4 bottom-20 z-20 flex size-14 items-center justify-center rounded-full bg-indigo-600 text-white shadow-lg hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 sm:hidden"
        >
          <Plus aria-hidden="true" className="size-6" />
        </Link>
      )}

      {filtersOpen && (
        <Dialog
          title={`Filter ${title.toLowerCase()}`}
          variant="sheet"
          onClose={() => setFiltersOpen(false)}
        >
          <div className="flex flex-col gap-3">
            {filters}
            <Button onClick={() => setFiltersOpen(false)}>Show results</Button>
          </div>
        </Dialog>
      )}
    </>
  );
}

/** Loading, error and empty states, then the rows and pagination. */
export function EntryListBody<
  T extends { data: unknown[]; page: number; pageSize: number; total: number },
>({
  list,
  result,
  noun,
  emptyMessage,
  newLabel,
  newPath,
  children,
}: {
  list: EntryList;
  result: UseQueryResult<T>;
  /** Plural, lowercase, e.g. "notes". */
  noun: string;
  emptyMessage: string;
  newLabel?: string;
  newPath?: string;
  children: (data: T) => ReactNode;
}) {
  const { readOnly } = useEntryScope();
  const { activeFilters, clearFilters, detailState, pageTooHigh, update } = list;
  const { data, isPending, isError, error, isFetching } = result;

  if (isPending || pageTooHigh) {
    return (
      <div role="status" className="flex justify-center p-10 text-slate-500">
        <Spinner className="size-6" />
        <span className="sr-only">Loading {noun}…</span>
      </div>
    );
  }
  if (isError) {
    const badFilters = error instanceof ApiError && error.code === 'VALIDATION_ERROR';
    return (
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
  }
  if (data.total === 0) {
    return (
      <Card>
        <p className="text-sm text-slate-600">
          {activeFilters
            ? `No ${noun} match these filters.`
            : readOnly
              ? `No ${noun} yet.`
              : emptyMessage}
        </p>
        {activeFilters > 0 ? (
          <Button variant="secondary" className="mt-4" onClick={clearFilters}>
            Clear filters
          </Button>
        ) : (
          newPath &&
          !readOnly && (
            <Link to={newPath} state={detailState} className={buttonClasses('primary', 'mt-4')}>
              {newLabel}
            </Link>
          )
        )}
      </Card>
    );
  }

  const first = (data.page - 1) * data.pageSize + 1;
  const last = first + data.data.length - 1;
  return (
    <div aria-busy={isFetching || undefined}>
      {children(data)}
      <nav
        aria-label="Pagination"
        className="mt-4 flex items-center justify-between gap-2 pb-16 text-sm text-slate-600 sm:pb-0"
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

/** Loading and error states for a single-entry page. */
export function EntryLoadState({
  query,
  noun,
  listPath,
  listLabel,
}: {
  query: UseQueryResult<unknown>;
  /** Singular, capitalised, e.g. "Note". */
  noun: string;
  listPath: string;
  listLabel: string;
}) {
  if (query.isPending) return <FullPageSpinner />;
  const missing = query.error instanceof ApiError && query.error.code === 'NOT_FOUND';
  return (
    <Card title={missing ? `${noun} not found` : `Could not load this ${noun.toLowerCase()}`}>
      <p className="text-sm text-slate-600">
        {missing ? 'It may have been deleted.' : errorMessage(query.error)}
      </p>
      <Link to={listPath} className="link mt-4 inline-block text-sm">
        {listLabel}
      </Link>
    </Card>
  );
}
