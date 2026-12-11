"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { Alert, Badge, Button, Card, EmptyState, Input, PageHeader, Spinner } from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { errorMessage } from "@/lib/api/errors";
import { searchDiary } from "./api";
import { HighlightText } from "./HighlightText";
import { SEARCH_ENTITY_LABELS, SEARCH_ENTITY_TYPES, type SearchEntityType } from "./types";

const DEBOUNCE_MS = 250;
const FULL_PAGE_LIMIT = 20;

interface SearchFilters {
  q: string;
  types: SearchEntityType[];
  from: string;
  to: string;
}

function parseTypesParam(params: URLSearchParams): SearchEntityType[] {
  const raw = params.getAll("types").flatMap((value) => value.split(","));
  const seen = new Set<SearchEntityType>();
  for (const token of raw) {
    const normalized = token.trim().toUpperCase() as SearchEntityType;
    if (SEARCH_ENTITY_TYPES.includes(normalized)) {
      seen.add(normalized);
    }
  }
  return SEARCH_ENTITY_TYPES.filter((type) => seen.has(type));
}

function parseFilters(params: URLSearchParams): SearchFilters {
  return {
    q: params.get("q") ?? "",
    types: parseTypesParam(params),
    from: params.get("from") ?? "",
    to: params.get("to") ?? "",
  };
}

function buildSearchUrl(pathname: string, filters: SearchFilters): string {
  const params = new URLSearchParams();
  if (filters.q.trim()) params.set("q", filters.q.trim());
  if (filters.types.length > 0) params.set("types", filters.types.join(","));
  if (filters.from) params.set("from", filters.from);
  if (filters.to) params.set("to", filters.to);
  const qs = params.toString();
  return qs ? `${pathname}?${qs}` : pathname;
}

function formatDate(timestamp: string): string {
  return timestamp.slice(0, 10);
}

export function SearchPageView() {
  const { user } = useAuth();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const searchParamsKey = searchParams.toString();
  const [syncedKey, setSyncedKey] = useState(searchParamsKey);
  const initial = parseFilters(searchParams);

  const [queryInput, setQueryInput] = useState(initial.q);
  const [debouncedQuery, setDebouncedQuery] = useState(initial.q.trim());
  const [selectedTypes, setSelectedTypes] = useState<SearchEntityType[]>(initial.types);
  const [fromDate, setFromDate] = useState(initial.from);
  const [toDate, setToDate] = useState(initial.to);

  if (searchParamsKey !== syncedKey) {
    const next = parseFilters(new URLSearchParams(searchParamsKey));
    setSyncedKey(searchParamsKey);
    setQueryInput(next.q);
    setDebouncedQuery(next.q.trim());
    setSelectedTypes(next.types);
    setFromDate(next.from);
    setToDate(next.to);
  }

  useEffect(() => {
    const trimmed = queryInput.trim();
    if (trimmed === debouncedQuery) return;
    const timer = window.setTimeout(() => {
      setDebouncedQuery(trimmed);
      router.replace(buildSearchUrl(pathname, { q: trimmed, types: selectedTypes, from: fromDate, to: toDate }), {
        scroll: false,
      });
    }, DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [queryInput, debouncedQuery, pathname, router, selectedTypes, fromDate, toDate]);

  const dateRangeInvalid = Boolean(fromDate && toDate && fromDate > toDate);
  const hasFilters = Boolean(queryInput.trim() || selectedTypes.length > 0 || fromDate || toDate);

  const searchQuery = useQuery({
    queryKey: ["search", "page", user?.id, debouncedQuery, selectedTypes.join(","), fromDate, toDate],
    queryFn: ({ signal }) =>
      searchDiary(
        {
          q: debouncedQuery,
          types: selectedTypes.length > 0 ? selectedTypes : undefined,
          from: fromDate || undefined,
          to: toDate || undefined,
          limitPerType: FULL_PAGE_LIMIT,
        },
        signal,
      ),
    enabled: Boolean(user) && debouncedQuery.length >= 2 && !dateRangeInvalid,
  });

  if (!user) return null;

  function syncUrl(next: SearchFilters) {
    router.replace(buildSearchUrl(pathname, next), { scroll: false });
  }

  function handleToggleType(type: SearchEntityType) {
    const nextTypes = selectedTypes.includes(type)
      ? selectedTypes.filter((item) => item !== type)
      : SEARCH_ENTITY_TYPES.filter((item) => item === type || selectedTypes.includes(item));
    setSelectedTypes(nextTypes);
    syncUrl({ q: queryInput.trim(), types: nextTypes, from: fromDate, to: toDate });
  }

  function handleFromChange(value: string) {
    setFromDate(value);
    syncUrl({ q: queryInput.trim(), types: selectedTypes, from: value, to: toDate });
  }

  function handleToChange(value: string) {
    setToDate(value);
    syncUrl({ q: queryInput.trim(), types: selectedTypes, from: fromDate, to: value });
  }

  function handleClear() {
    setQueryInput("");
    setDebouncedQuery("");
    setSelectedTypes([]);
    setFromDate("");
    setToDate("");
    router.replace(pathname, { scroll: false });
  }

  function handleSubmit(event: FormEvent) {
    event.preventDefault();
    const trimmed = queryInput.trim();
    setDebouncedQuery(trimmed);
    syncUrl({ q: trimmed, types: selectedTypes, from: fromDate, to: toDate });
  }

  const data = searchQuery.data;
  const groups = (data?.groups ?? []).filter((group) => group.items.length > 0);

  return (
    <div data-testid="search-page">
      <PageHeader
        title="Search"
        description="Search across your onboarding tasks, issues, feedback, and diary notes."
      />

      <Card className="mb-6" data-testid="search-filters">
        <form onSubmit={handleSubmit} noValidate className="flex flex-col gap-4">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <div className="sm:col-span-2">
              <Input
                label="Search query"
                type="search"
                placeholder="Enter at least 2 characters…"
                value={queryInput}
                onChange={(event) => setQueryInput(event.target.value)}
                data-testid="search-page-input"
              />
            </div>

            <Input
              label="From date"
              type="date"
              value={fromDate}
              onChange={(event) => handleFromChange(event.target.value)}
              error={dateRangeInvalid ? "From date must be on or before To date." : undefined}
              data-testid="search-filter-from"
            />

            <Input
              label="To date"
              type="date"
              value={toDate}
              onChange={(event) => handleToChange(event.target.value)}
              data-testid="search-filter-to"
            />
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3">
            <fieldset className="flex flex-wrap items-center gap-3">
              <legend className="sr-only">Filter by entity type</legend>
              <span className="text-muted text-xs font-semibold tracking-wide uppercase">Types:</span>
              {SEARCH_ENTITY_TYPES.map((type) => {
                const checked = selectedTypes.includes(type);
                return (
                  <label
                    key={type}
                    className="text-foreground inline-flex cursor-pointer items-center gap-2 text-sm font-medium"
                  >
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() => handleToggleType(type)}
                      className="border-border accent-primary focus-visible:outline-primary size-4 rounded focus-visible:outline-2 focus-visible:outline-offset-2"
                      data-testid={`search-filter-type-${type}`}
                    />
                    {SEARCH_ENTITY_LABELS[type]}
                  </label>
                );
              })}
            </fieldset>

            {hasFilters ? (
              <Button type="button" variant="secondary" onClick={handleClear} data-testid="search-filter-clear">
                Clear
              </Button>
            ) : null}
          </div>
        </form>
      </Card>

      {dateRangeInvalid ? (
        <Alert tone="danger" title="Invalid date range" data-testid="search-date-error">
          From date must be on or before To date.
        </Alert>
      ) : debouncedQuery.length < 2 ? (
        <EmptyState
          title="Start searching"
          description="Type at least 2 characters to search across tasks, issues, feedback, and diary notes."
          data-testid="search-prompt-state"
        />
      ) : searchQuery.isPending ? (
        <div className="flex justify-center py-12">
          <Spinner label="Searching…" showLabel data-testid="search-loading" />
        </div>
      ) : searchQuery.isError ? (
        <Alert tone="danger" title="Could not complete search" data-testid="search-error">
          <p>{errorMessage(searchQuery.error)}</p>
          <div className="mt-3">
            <Button variant="secondary" onClick={() => searchQuery.refetch()} data-testid="search-retry">
              Retry
            </Button>
          </div>
        </Alert>
      ) : data && groups.length === 0 ? (
        <EmptyState
          title="No matching results"
          description={`No tasks, issues, feedback, or notes matched "${debouncedQuery}".`}
          action={
            <Button variant="secondary" onClick={handleClear} data-testid="search-empty-clear">
              Clear filters
            </Button>
          }
          data-testid="search-empty"
        />
      ) : data ? (
        <div className="flex flex-col gap-6">
          <div className="flex items-center justify-between">
            <p className="text-muted text-sm" data-testid="search-total-count">
              {data.totalMatches} {data.totalMatches === 1 ? "result" : "results"} for &ldquo;{data.query}&rdquo;
            </p>
          </div>

          {groups.map((group) => (
            <Card key={group.type} data-testid={`search-group-${group.type}`}>
              <div className="border-border mb-3 flex items-center justify-between border-b pb-2">
                <h2 className="text-base font-semibold">{SEARCH_ENTITY_LABELS[group.type]}</h2>
                <Badge tone="info" data-testid={`search-group-count-${group.type}`}>
                  {group.totalCount}
                </Badge>
              </div>
              <ul className="divide-border divide-y">
                {group.items.map((hit) => (
                  <li key={`${hit.type}-${hit.id}`} className="py-3 first:pt-0 last:pb-0">
                    <Link
                      href={hit.targetUrl}
                      className="rounded-control hover:bg-neutral-soft focus-visible:outline-primary block p-2 transition-colors focus-visible:outline-2 focus-visible:outline-offset-2"
                      data-testid={`search-hit-${hit.type}-${hit.id}`}
                    >
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <span className="text-foreground font-medium">
                          <HighlightText text={hit.title} highlights={hit.titleHighlights} />
                        </span>
                        <span className="text-muted text-xs">{formatDate(hit.timestamp)}</span>
                      </div>
                      {hit.snippet ? (
                        <p className="text-muted mt-1 text-sm">
                          <HighlightText text={hit.snippet} highlights={hit.snippetHighlights} />
                        </p>
                      ) : null}
                      {hit.subtitle ? <p className="text-muted mt-1 text-xs">{hit.subtitle}</p> : null}
                    </Link>
                  </li>
                ))}
              </ul>
            </Card>
          ))}
        </div>
      ) : null}
    </div>
  );
}
