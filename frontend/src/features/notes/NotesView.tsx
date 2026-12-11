"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import {
  Alert,
  Badge,
  Button,
  Card,
  EmptyState,
  Input,
  PageHeader,
  Pagination,
  Spinner,
  Table,
  type TableColumn,
} from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { errorMessage } from "@/lib/api/errors";
import { createNote, deleteNote, listNotes, updateNote, type Note, type NoteRequest } from "./api";
import { DeleteNoteModal } from "./DeleteNoteModal";
import { NoteDetailModal } from "./NoteDetailModal";
import { NoteFormModal } from "./NoteFormModal";

const PAGE_SIZE = 10;

type Filters = {
  q: string;
  from: string;
  to: string;
  page: number;
};

type Feedback = { tone: "success" | "danger"; text: string } | null;

function parseFilters(searchParams: URLSearchParams): Filters {
  const rawPage = Number.parseInt(searchParams.get("page") ?? "0", 10);
  return {
    q: searchParams.get("q") ?? "",
    from: searchParams.get("from") ?? "",
    to: searchParams.get("to") ?? "",
    page: Number.isFinite(rawPage) && rawPage > 0 ? rawPage : 0,
  };
}

function buildSearchString(filters: Filters): string {
  const params = new URLSearchParams();
  if (filters.q.trim()) params.set("q", filters.q.trim());
  if (filters.from) params.set("from", filters.from);
  if (filters.to) params.set("to", filters.to);
  if (filters.page > 0) params.set("page", String(filters.page));
  const query = params.toString();
  return query ? `?${query}` : "";
}

function excerpt(body: string, maxLength = 90): string {
  const singleLine = body.replace(/\s+/g, " ").trim();
  if (singleLine.length <= maxLength) return singleLine;
  return `${singleLine.slice(0, maxLength - 1)}…`;
}

export function NotesView() {
  const { user } = useAuth();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const queryClient = useQueryClient();

  const searchParamsKey = searchParams.toString();
  const [syncedSearchKey, setSyncedSearchKey] = useState(searchParamsKey);
  const [appliedFilters, setAppliedFilters] = useState<Filters>(() => parseFilters(searchParams));
  const [searchInput, setSearchInput] = useState(() => parseFilters(searchParams).q);
  const [fromInput, setFromInput] = useState(() => parseFilters(searchParams).from);
  const [toInput, setToInput] = useState(() => parseFilters(searchParams).to);
  const [dateRangeError, setDateRangeError] = useState<string | null>(null);

  const [feedback, setFeedback] = useState<Feedback>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [editingNote, setEditingNote] = useState<Note | null>(null);
  const [viewingNote, setViewingNote] = useState<Note | null>(null);
  const [deletingNote, setDeletingNote] = useState<Note | null>(null);

  const highlightParam = Number(searchParams.get("highlight") ?? "");
  const highlightId = Number.isInteger(highlightParam) && highlightParam > 0 ? highlightParam : null;

  if (searchParamsKey !== syncedSearchKey) {
    const next = parseFilters(new URLSearchParams(searchParamsKey));
    setSyncedSearchKey(searchParamsKey);
    setAppliedFilters(next);
    setSearchInput(next.q);
    setFromInput(next.from);
    setToInput(next.to);
    setDateRangeError(null);
  }

  useEffect(() => {
    return () => {
      setFeedback(null);
    };
  }, []);

  const hasActiveFilters = Boolean(appliedFilters.q || appliedFilters.from || appliedFilters.to);

  const notesQuery = useQuery({
    queryKey: ["notes", user?.id, appliedFilters.q, appliedFilters.from, appliedFilters.to, appliedFilters.page],
    queryFn: () =>
      listNotes({
        q: appliedFilters.q || undefined,
        from: appliedFilters.from || undefined,
        to: appliedFilters.to || undefined,
        page: appliedFilters.page,
        size: PAGE_SIZE,
      }),
    enabled: Boolean(user),
  });

  useEffect(() => {
    if (!highlightId || !notesQuery.data?.items.some((note) => note.id === highlightId)) return;
    const row = document.querySelector(`[data-testid="note-row-${highlightId}"]`);
    if (row && typeof row.scrollIntoView === "function") {
      row.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  }, [highlightId, notesQuery.data]);

  const saveMutation = useMutation({
    mutationFn: ({ values, existingId }: { values: NoteRequest; existingId: number | null }) =>
      existingId !== null ? updateNote(existingId, values) : createNote(values),
    onSuccess: (_saved, { existingId }) => {
      setFeedback({ tone: "success", text: existingId !== null ? "Note updated." : "Note created." });
      return queryClient.invalidateQueries({ queryKey: ["notes"] });
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (id: number) => deleteNote(id),
    onSuccess: () => {
      setFeedback({ tone: "success", text: "Note deleted." });
      if (appliedFilters.page > 0 && (notesQuery.data?.items.length ?? 0) <= 1) {
        const next = { ...appliedFilters, page: appliedFilters.page - 1 };
        setAppliedFilters(next);
        router.replace(`${pathname}${buildSearchString(next)}`);
      }
      return queryClient.invalidateQueries({ queryKey: ["notes"] });
    },
  });

  if (!user) return null;

  const updateFilters = (next: Filters) => {
    setAppliedFilters(next);
    router.replace(`${pathname}${buildSearchString(next)}`);
  };

  const handleApplyFilters = (event: FormEvent) => {
    event.preventDefault();
    if (fromInput && toInput && fromInput > toInput) {
      setDateRangeError("From date must be on or before To date.");
      return;
    }
    setDateRangeError(null);
    updateFilters({
      q: searchInput.trim(),
      from: fromInput,
      to: toInput,
      page: 0,
    });
  };

  const handleClearFilters = () => {
    setSearchInput("");
    setFromInput("");
    setToInput("");
    setDateRangeError(null);
    updateFilters({ q: "", from: "", to: "", page: 0 });
  };

  const handlePageChange = (nextPage: number) => {
    updateFilters({ ...appliedFilters, page: nextPage });
  };

  const openCreateModal = () => {
    setEditingNote(null);
    setFormOpen(true);
  };

  const openEditModal = (note: Note) => {
    setViewingNote(null);
    setEditingNote(note);
    setFormOpen(true);
  };

  const openDeleteModal = (note: Note) => {
    setViewingNote(null);
    setDeletingNote(note);
  };

  const columns: TableColumn<Note>[] = [
    {
      key: "entryDate",
      header: "Date",
      className: "whitespace-nowrap",
      cell: (note) => <span data-testid={`note-date-${note.id}`}>{note.entryDate}</span>,
    },
    {
      key: "title",
      header: "Note",
      cell: (note) => (
        <div
          className={`min-w-48 ${
            note.id === highlightId ? "bg-primary-soft/60 ring-primary/40 rounded-control px-2 py-1 ring-1" : ""
          }`}
          data-highlighted={note.id === highlightId ? "true" : undefined}
        >
          <button
            type="button"
            onClick={() => setViewingNote(note)}
            className="text-foreground hover:text-primary focus-visible:outline-primary text-left font-medium underline-offset-2 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2"
            data-testid={`note-title-${note.id}`}
          >
            {note.title}
          </button>
          <p className="text-muted mt-0.5 text-xs">{excerpt(note.body)}</p>
        </div>
      ),
    },
    {
      key: "visibility",
      header: "Visibility",
      className: "whitespace-nowrap",
      cell: (note) => (
        <Badge tone={note.isPrivate ? "neutral" : "info"} data-testid={`note-visibility-${note.id}`}>
          {note.isPrivate ? "Private" : "Shared"}
        </Badge>
      ),
    },
    {
      key: "author",
      header: "Author",
      className: "whitespace-nowrap",
      cell: (note) => (
        <span data-testid={`note-author-${note.id}`}>
          {note.authorName}
          {note.authorId === user.id ? " (You)" : ""}
        </span>
      ),
    },
    {
      key: "actions",
      header: "Actions",
      className: "whitespace-nowrap text-right",
      cell: (note) => {
        const isAuthor = note.authorId === user.id;
        return (
          <div className="flex justify-end gap-1">
            <Button
              variant="ghost"
              className="px-2.5 py-1 text-xs"
              onClick={() => setViewingNote(note)}
              data-testid={`note-view-${note.id}`}
            >
              View
            </Button>
            {isAuthor ? (
              <>
                <Button
                  variant="ghost"
                  className="px-2.5 py-1 text-xs"
                  onClick={() => openEditModal(note)}
                  data-testid={`note-edit-${note.id}`}
                >
                  Edit
                </Button>
                <Button
                  variant="ghost"
                  className="text-danger hover:text-danger px-2.5 py-1 text-xs"
                  onClick={() => openDeleteModal(note)}
                  data-testid={`note-delete-${note.id}`}
                >
                  Delete
                </Button>
              </>
            ) : null}
          </div>
        );
      },
    },
  ];

  const pageData = notesQuery.data;

  return (
    <div data-testid="notes-page">
      <PageHeader
        title="Diary notes"
        description={
          user.role === "MANAGER"
            ? "Your personal diary notes and notes shared with you by your recruits."
            : "Record your onboarding journey. Notes are private by default unless shared with your manager."
        }
        actions={
          <Button onClick={openCreateModal} data-testid="notes-new-button">
            New note
          </Button>
        }
      />

      <div className="flex flex-col gap-6">
        {feedback ? (
          <Alert tone={feedback.tone} data-testid="notes-feedback">
            {feedback.text}
          </Alert>
        ) : null}

        <Card data-testid="notes-filters">
          <form onSubmit={handleApplyFilters} noValidate className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <Input
              label="Search"
              type="search"
              placeholder="Search title or content…"
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
              data-testid="notes-search-input"
            />
            <Input
              label="From date"
              type="date"
              value={fromInput}
              onChange={(event) => setFromInput(event.target.value)}
              error={dateRangeError ?? undefined}
              data-testid="notes-from-input"
            />
            <Input
              label="To date"
              type="date"
              value={toInput}
              onChange={(event) => setToInput(event.target.value)}
              data-testid="notes-to-input"
            />
            <div className="flex items-end gap-2">
              <Button type="submit" data-testid="notes-filter-apply">
                Apply filters
              </Button>
              {hasActiveFilters || searchInput || fromInput || toInput ? (
                <Button variant="secondary" onClick={handleClearFilters} data-testid="notes-filter-clear">
                  Clear
                </Button>
              ) : null}
            </div>
          </form>
        </Card>

        {notesQuery.isPending ? (
          <div className="flex justify-center py-12">
            <Spinner showLabel label="Loading notes…" data-testid="notes-loading" />
          </div>
        ) : notesQuery.isError ? (
          <Alert tone="danger" title="Could not load diary notes" data-testid="notes-error">
            <p>{errorMessage(notesQuery.error)}</p>
            <div className="mt-3">
              <Button variant="secondary" onClick={() => notesQuery.refetch()} data-testid="notes-retry-button">
                Retry
              </Button>
            </div>
          </Alert>
        ) : pageData && pageData.items.length === 0 && pageData.totalElements > 0 && appliedFilters.page > 0 ? (
          <div>
            <EmptyState
              title="No notes on this page"
              description="The remaining diary notes are on an earlier page."
              action={
                <Button
                  variant="secondary"
                  onClick={() =>
                    handlePageChange(Math.max(0, Math.ceil(pageData.totalElements / Math.max(pageData.size, 1)) - 1))
                  }
                  data-testid="notes-empty-prev-page"
                >
                  Go to last available page
                </Button>
              }
              data-testid="notes-empty"
            />
            <Pagination
              page={pageData.page}
              size={pageData.size}
              totalElements={pageData.totalElements}
              onPageChange={handlePageChange}
              data-testid="notes-pagination"
            />
          </div>
        ) : pageData && pageData.items.length === 0 ? (
          <EmptyState
            title={hasActiveFilters ? "No matching notes" : "No diary notes yet"}
            description={
              hasActiveFilters
                ? "Try adjusting your search query or date range."
                : "Start documenting your onboarding journey with your first note."
            }
            action={
              hasActiveFilters ? (
                <Button variant="secondary" onClick={handleClearFilters} data-testid="notes-empty-clear">
                  Clear filters
                </Button>
              ) : (
                <Button onClick={openCreateModal} data-testid="notes-empty-create">
                  New note
                </Button>
              )
            }
            data-testid="notes-empty"
          />
        ) : pageData ? (
          <div>
            <Table
              columns={columns}
              rows={pageData.items}
              rowKey={(note) => note.id}
              rowTestId={(note) => `note-row-${note.id}`}
              caption="Diary notes"
              data-testid="notes-table"
            />
            <Pagination
              page={pageData.page}
              size={pageData.size}
              totalElements={pageData.totalElements}
              onPageChange={handlePageChange}
              data-testid="notes-pagination"
            />
          </div>
        ) : null}
      </div>

      {formOpen ? (
        <NoteFormModal
          key={editingNote ? `edit-${editingNote.id}` : "create"}
          open
          note={editingNote}
          onClose={() => setFormOpen(false)}
          onSave={async (values, existingId) => {
            await saveMutation.mutateAsync({ values, existingId });
          }}
        />
      ) : null}

      <NoteDetailModal
        note={viewingNote}
        currentUserId={user.id}
        onClose={() => setViewingNote(null)}
        onEdit={openEditModal}
        onDelete={openDeleteModal}
      />

      {deletingNote ? (
        <DeleteNoteModal
          key={deletingNote.id}
          note={deletingNote}
          onClose={() => setDeletingNote(null)}
          onConfirm={async (id) => {
            await deleteMutation.mutateAsync(id);
          }}
        />
      ) : null}
    </div>
  );
}
