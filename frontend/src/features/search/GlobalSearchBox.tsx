"use client";

import { useQuery } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useEffect, useId, useRef, useState, type KeyboardEvent } from "react";
import { Alert, Badge, Button, Spinner } from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { errorMessage } from "@/lib/api/errors";
import { searchDiary } from "./api";
import { HighlightText } from "./HighlightText";
import { SEARCH_ENTITY_LABELS, SEARCH_ENTITY_TYPES, type SearchEntityType } from "./types";

type ChipType = "ALL" | SearchEntityType;

const CHIP_OPTIONS: { value: ChipType; label: string }[] = [
  { value: "ALL", label: "All" },
  ...SEARCH_ENTITY_TYPES.map((type) => ({ value: type, label: SEARCH_ENTITY_LABELS[type] })),
];

const DEBOUNCE_MS = 250;

function formatShortDate(timestamp: string): string {
  return timestamp.slice(0, 10);
}

export function GlobalSearchBox() {
  const { user } = useAuth();
  const router = useRouter();
  const popoverId = useId();
  const containerRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  const [inputValue, setInputValue] = useState("");
  const [debouncedQuery, setDebouncedQuery] = useState("");
  const [activeChip, setActiveChip] = useState<ChipType>("ALL");
  const [open, setOpen] = useState(false);

  const trimmedInput = inputValue.trim();

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedQuery(trimmedInput);
    }, DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [trimmedInput]);

  useEffect(() => {
    function handleKeyDown(event: globalThis.KeyboardEvent) {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        inputRef.current?.focus();
        setOpen(true);
      } else if (event.key === "Escape") {
        setOpen(false);
      }
    }

    function handleMouseDown(event: MouseEvent) {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    document.addEventListener("mousedown", handleMouseDown);
    return () => {
      window.removeEventListener("keydown", handleKeyDown);
      document.removeEventListener("mousedown", handleMouseDown);
    };
  }, []);

  const searchQuery = useQuery({
    queryKey: ["search", "quick", user?.id, debouncedQuery, activeChip],
    queryFn: ({ signal }) =>
      searchDiary(
        {
          q: debouncedQuery,
          types: activeChip === "ALL" ? undefined : [activeChip],
          limitPerType: 5,
        },
        signal,
      ),
    enabled: Boolean(user) && open && debouncedQuery.length >= 2,
  });

  if (!user) return null;

  function buildSearchPageUrl() {
    const params = new URLSearchParams();
    if (trimmedInput) params.set("q", trimmedInput);
    if (activeChip !== "ALL") params.set("types", activeChip);
    const qs = params.toString();
    return qs ? `/search?${qs}` : "/search";
  }

  function handleViewAll() {
    setOpen(false);
    router.push(buildSearchPageUrl());
  }

  function handleSelectHit(targetUrl: string) {
    setOpen(false);
    router.push(targetUrl);
  }

  function handleInputKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Enter") {
      event.preventDefault();
      if (trimmedInput.length >= 2) {
        handleViewAll();
      }
    } else if (event.key === "Escape") {
      event.preventDefault();
      setOpen(false);
      inputRef.current?.blur();
    }
  }

  const groups = (searchQuery.data?.groups ?? []).filter((group) => group.items.length > 0);
  const hasMinLength = debouncedQuery.length >= 2;
  const isWaitingForDebounce = trimmedInput.length >= 2 && trimmedInput !== debouncedQuery;

  return (
    <div ref={containerRef} className="relative w-full md:w-72" data-testid="global-search-container">
      <div className="relative flex items-center">
        <input
          ref={inputRef}
          type="search"
          role="combobox"
          aria-label="Global search"
          aria-expanded={open}
          aria-controls={popoverId}
          aria-autocomplete="list"
          placeholder="Search diary… (Ctrl+K)"
          value={inputValue}
          onFocus={() => setOpen(true)}
          onChange={(event) => {
            setInputValue(event.target.value);
            setOpen(true);
          }}
          onKeyDown={handleInputKeyDown}
          className="rounded-control border-border bg-surface text-foreground placeholder:text-muted focus-visible:outline-primary w-full border px-3 py-1.5 text-sm focus-visible:outline-2 focus-visible:outline-offset-2"
          data-testid="global-search-input"
        />
      </div>

      {open ? (
        <div
          id={popoverId}
          role="region"
          aria-label="Search results"
          className="rounded-card border-border bg-surface absolute right-0 left-0 z-40 mt-2 max-h-[28rem] overflow-y-auto border p-3 shadow-lg md:w-96"
          data-testid="global-search-popover"
        >
          <div
            className="border-border mb-3 flex flex-wrap gap-1.5 border-b pb-2"
            role="group"
            aria-label="Filter by type"
          >
            {CHIP_OPTIONS.map((chip) => {
              const selected = activeChip === chip.value;
              return (
                <button
                  key={chip.value}
                  type="button"
                  aria-pressed={selected}
                  onClick={() => setActiveChip(chip.value)}
                  className={`rounded-full px-2.5 py-0.5 text-xs font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 ${
                    selected
                      ? "bg-primary text-primary-foreground focus-visible:outline-primary"
                      : "bg-neutral-soft text-muted hover:text-foreground focus-visible:outline-primary"
                  }`}
                  data-testid={`search-chip-${chip.value}`}
                >
                  {chip.label}
                </button>
              );
            })}
          </div>

          {trimmedInput.length < 2 ? (
            <p className="text-muted py-4 text-center text-xs" data-testid="global-search-hint">
              Type at least 2 characters to search tasks, issues, feedback, and notes.
            </p>
          ) : isWaitingForDebounce || (hasMinLength && searchQuery.isPending) ? (
            <div className="flex justify-center py-6">
              <Spinner label="Searching…" showLabel data-testid="global-search-loading" />
            </div>
          ) : searchQuery.isError ? (
            <Alert tone="danger" title="Search failed" data-testid="global-search-error">
              <p>{errorMessage(searchQuery.error)}</p>
            </Alert>
          ) : groups.length === 0 ? (
            <p className="text-muted py-4 text-center text-sm" data-testid="global-search-empty">
              No results for &ldquo;{debouncedQuery}&rdquo;.
            </p>
          ) : (
            <div className="flex flex-col gap-3">
              {groups.map((group) => (
                <section key={group.type} data-testid={`search-group-${group.type}`}>
                  <div className="mb-1.5 flex items-center justify-between">
                    <h3 className="text-muted text-xs font-semibold tracking-wide uppercase">
                      {SEARCH_ENTITY_LABELS[group.type]}
                    </h3>
                    <Badge tone="neutral">{group.totalCount}</Badge>
                  </div>
                  <ul className="flex flex-col gap-1">
                    {group.items.map((hit) => (
                      <li key={`${hit.type}-${hit.id}`}>
                        <button
                          type="button"
                          onClick={() => handleSelectHit(hit.targetUrl)}
                          className="rounded-control hover:bg-neutral-soft focus-visible:outline-primary block w-full px-2.5 py-2 text-left focus-visible:outline-2 focus-visible:outline-offset-2"
                          data-testid={`search-hit-${hit.type}-${hit.id}`}
                        >
                          <div className="flex items-start justify-between gap-2">
                            <span className="text-foreground text-sm font-medium">
                              <HighlightText text={hit.title} highlights={hit.titleHighlights} />
                            </span>
                            <span className="text-muted shrink-0 text-xs">{formatShortDate(hit.timestamp)}</span>
                          </div>
                          {hit.snippet ? (
                            <p className="text-muted mt-0.5 line-clamp-2 text-xs">
                              <HighlightText text={hit.snippet} highlights={hit.snippetHighlights} />
                            </p>
                          ) : null}
                          {hit.subtitle ? <p className="text-muted mt-0.5 text-xs">{hit.subtitle}</p> : null}
                        </button>
                      </li>
                    ))}
                  </ul>
                </section>
              ))}
            </div>
          )}

          {trimmedInput.length >= 2 ? (
            <div className="border-border mt-3 flex justify-end border-t pt-2">
              <Button
                variant="ghost"
                className="px-2.5 py-1 text-xs"
                onClick={handleViewAll}
                data-testid="global-search-view-all"
              >
                View all results
              </Button>
            </div>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}
