import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useEffect } from 'react';
import { useLocation, useSearchParams } from 'react-router-dom';
import { useEntryScope } from './entry-scope';

interface ListPage {
  page: number;
  pageSize: number;
  total: number;
}

/**
 * URL-driven list state shared by the feedback and notes lists (same behaviour as the task
 * list): filters, sort and page live in the query string, and a page past the end (e.g. after
 * deleting the last entry on it) moves to the new last page.
 */
export function useEntryList<T extends ListPage>({
  filterKeys,
  queryKey,
  fetch,
}: {
  filterKeys: readonly string[];
  queryKey: (query: string) => readonly unknown[];
  fetch: (query: string) => Promise<T>;
}) {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const query = useEntryScope().withOwner(apiQuery(params, [...filterKeys, 'sort', 'page']));
  const result = useQuery({
    queryKey: queryKey(query),
    queryFn: () => fetch(query),
    placeholderData: keepPreviousData,
  });
  const { data, isPlaceholderData } = result;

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

  return {
    params,
    result,
    pageTooHigh,
    activeFilters: filterKeys.filter((key) => params.get(key)).length,
    update,
    setFilter: (key: string, value: string) => update({ [key]: value, page: '' }),
    clearFilters: () => setParams({}, { replace: true }),
    /** Router state for links out of the list, so "back" restores these filters. */
    detailState: { listSearch: location.search },
  };
}

/** The list query sent to the API: only known, non-empty URL parameters, in a stable order. */
function apiQuery(params: URLSearchParams, keys: readonly string[]): string {
  const query = new URLSearchParams();
  for (const key of keys) {
    const value = params.get(key);
    if (value) query.set(key, value);
  }
  return query.toString();
}

/** `base` with the filters the list had when the user left it, if they came from it. */
export function useEntryListPath(base: string): string {
  const state = useLocation().state as { listSearch?: string } | null;
  return `${base}${state?.listSearch ?? ''}`;
}
