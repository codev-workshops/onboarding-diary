import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it } from "vitest";
import { session } from "@/lib/auth/session";
import { mockAccessToken } from "@/mocks/handlers/auth";
import { resetNotesMocks } from "@/mocks/handlers/notes";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import type { Note } from "./api";
import { NotesView } from "./NotesView";
import { todayIsoDate } from "./schemas";

afterEach(() => {
  resetNotesMocks();
});

describe("NotesView", () => {
  it("lists the recruit's private and shared notes with badges and author info", async () => {
    signInAs("RECRUIT");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    const table = await screen.findByTestId("notes-table");
    expect(within(table).getByTestId("note-row-1")).toBeInTheDocument();
    expect(within(table).getByTestId("note-row-2")).toBeInTheDocument();
    expect(within(table).getByTestId("note-row-3")).toBeInTheDocument();
    // Manager and admin notes are not visible to recruit.
    expect(within(table).queryByTestId("note-row-4")).not.toBeInTheDocument();
    expect(within(table).queryByTestId("note-row-5")).not.toBeInTheDocument();

    expect(screen.getByTestId("note-visibility-1")).toHaveTextContent("Shared");
    expect(screen.getByTestId("note-visibility-2")).toHaveTextContent("Private");
    expect(screen.getByTestId("note-author-1")).toHaveTextContent("Riley Recruit (You)");
  });

  it("filters notes by search query and date range, validates range, and clears filters", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    await screen.findByTestId("notes-table");

    // Search filter
    await user.type(screen.getByTestId("notes-search-input"), "Flyway");
    await user.click(screen.getByTestId("notes-filter-apply"));

    await waitFor(() => {
      expect(screen.getByTestId("note-row-2")).toBeInTheDocument();
      expect(screen.queryByTestId("note-row-1")).not.toBeInTheDocument();
      expect(screen.queryByTestId("note-row-3")).not.toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenCalledWith("/notes?q=Flyway");

    // Clear filters
    await user.click(screen.getByTestId("notes-filter-clear"));
    await waitFor(() => {
      expect(screen.getByTestId("note-row-1")).toBeInTheDocument();
      expect(screen.getByTestId("note-row-2")).toBeInTheDocument();
      expect(screen.getByTestId("note-row-3")).toBeInTheDocument();
    });

    // Invalid date range (from > to)
    await user.type(screen.getByTestId("notes-from-input"), "2026-01-12");
    await user.type(screen.getByTestId("notes-to-input"), "2026-01-06");
    await user.click(screen.getByTestId("notes-filter-apply"));
    expect(await screen.findByTestId("notes-from-input-error")).toHaveTextContent(
      "From date must be on or before To date.",
    );

    // Valid date range
    await user.clear(screen.getByTestId("notes-from-input"));
    await user.clear(screen.getByTestId("notes-to-input"));
    await user.type(screen.getByTestId("notes-from-input"), "2026-01-07");
    await user.type(screen.getByTestId("notes-to-input"), "2026-01-10");
    await user.click(screen.getByTestId("notes-filter-apply"));

    await waitFor(() => {
      expect(screen.getByTestId("note-row-2")).toBeInTheDocument();
      expect(screen.queryByTestId("note-row-1")).not.toBeInTheDocument();
      expect(screen.queryByTestId("note-row-3")).not.toBeInTheDocument();
    });

    // No matches shows empty state with clear action
    await user.type(screen.getByTestId("notes-search-input"), "nonexistent-keyword");
    await user.click(screen.getByTestId("notes-filter-apply"));
    expect(await screen.findByTestId("notes-empty")).toHaveTextContent("No matching notes");

    await user.click(screen.getByTestId("notes-empty-clear"));
    await waitFor(() => {
      expect(screen.getByTestId("note-row-1")).toBeInTheDocument();
    });
  });

  it("paginates notes across multiple pages", async () => {
    const manyNotes: Note[] = Array.from({ length: 12 }, (_, index) => ({
      id: index + 1,
      authorId: 3,
      authorName: "Riley Recruit",
      entryDate: `2026-01-${String(index + 1).padStart(2, "0")}`,
      title: `Diary entry #${index + 1}`,
      body: `Reflections for day ${index + 1}.`,
      isPrivate: true,
      createdAt: "2026-01-15T10:00:00Z",
      updatedAt: "2026-01-15T10:00:00Z",
    }));
    resetNotesMocks(manyNotes);

    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    await screen.findByTestId("notes-table");
    expect(screen.getByTestId("notes-pagination-status")).toHaveTextContent("Page 1 of 2");
    expect(screen.getByTestId("note-row-12")).toBeInTheDocument();
    expect(screen.queryByTestId("note-row-1")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("notes-pagination-next"));
    await waitFor(() => {
      expect(screen.getByTestId("notes-pagination-status")).toHaveTextContent("Page 2 of 2");
      expect(screen.getByTestId("note-row-1")).toBeInTheDocument();
      expect(screen.getByTestId("note-row-2")).toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenCalledWith("/notes?page=1");

    await user.click(screen.getByTestId("notes-pagination-prev"));
    await waitFor(() => {
      expect(screen.getByTestId("notes-pagination-status")).toHaveTextContent("Page 1 of 2");
    });
  });

  it("steps back to the previous page when deleting the last note on the final page", async () => {
    const elevenNotes: Note[] = Array.from({ length: 11 }, (_, index) => ({
      id: index + 1,
      authorId: 3,
      authorName: "Riley Recruit",
      entryDate: `2026-01-${String(index + 1).padStart(2, "0")}`,
      title: `Diary entry #${index + 1}`,
      body: `Reflections for day ${index + 1}.`,
      isPrivate: true,
      createdAt: "2026-01-15T10:00:00Z",
      updatedAt: "2026-01-15T10:00:00Z",
    }));
    resetNotesMocks(elevenNotes);

    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/notes?page=1");
    renderWithProviders(<NotesView />);

    await screen.findByTestId("note-row-1");
    expect(screen.getByTestId("notes-pagination-status")).toHaveTextContent("Page 2 of 2");

    await user.click(screen.getByTestId("note-delete-1"));
    const deleteModal = await screen.findByTestId("note-delete-modal");
    await user.click(within(deleteModal).getByTestId("note-delete-confirm"));

    expect(await screen.findByTestId("notes-feedback")).toHaveTextContent("Note deleted.");
    await waitFor(() => {
      expect(screen.getByTestId("note-row-11")).toBeInTheDocument();
      expect(screen.getByTestId("notes-pagination-status")).toHaveTextContent("Page 1 of 1");
    });
    expect(routerMock.replace).toHaveBeenCalledWith("/notes");
  });

  it("creates a private note by default and a shared note when toggled", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    await screen.findByTestId("notes-table");
    await user.click(screen.getByTestId("notes-new-button"));

    const modal = await screen.findByTestId("note-form-modal");
    expect(within(modal).getByTestId("note-entry-date-input")).toHaveValue(todayIsoDate());
    expect(within(modal).getByTestId("note-private-toggle")).toBeChecked();
    expect(within(modal).getByTestId("note-privacy-hint")).toHaveTextContent("Private — only you can read this note");

    // Validation errors when empty
    await user.click(within(modal).getByTestId("note-form-submit"));
    expect(await screen.findByTestId("note-title-input-error")).toHaveTextContent("Title is required");
    expect(await screen.findByTestId("note-body-input-error")).toHaveTextContent("Note content is required");

    // Create private note
    await user.type(within(modal).getByTestId("note-title-input"), "My private takeaway");
    await user.type(within(modal).getByTestId("note-body-input"), "Keeping this note private for self-review.");
    await user.click(within(modal).getByTestId("note-form-submit"));

    expect(await screen.findByTestId("notes-feedback")).toHaveTextContent("Note created.");
    const createdPrivateRow = await screen.findByTestId("note-row-6");
    expect(createdPrivateRow).toHaveTextContent("My private takeaway");
    expect(screen.getByTestId("note-visibility-6")).toHaveTextContent("Private");

    // Create shared note
    await user.click(screen.getByTestId("notes-new-button"));
    const sharedModal = await screen.findByTestId("note-form-modal");
    await user.type(within(sharedModal).getByTestId("note-title-input"), "Shared sprint update");
    await user.type(within(sharedModal).getByTestId("note-body-input"), "Sharing progress with Morgan.");
    await user.click(within(sharedModal).getByTestId("note-private-toggle"));
    expect(within(sharedModal).getByTestId("note-private-toggle")).not.toBeChecked();
    expect(within(sharedModal).getByTestId("note-privacy-hint")).toHaveTextContent(
      "Shared — visible to you and your manager.",
    );
    await user.click(within(sharedModal).getByTestId("note-form-submit"));

    const createdSharedRow = await screen.findByTestId("note-row-7");
    expect(createdSharedRow).toHaveTextContent("Shared sprint update");
    expect(screen.getByTestId("note-visibility-7")).toHaveTextContent("Shared");
  });

  it("opens note detail modal and edits an authored note", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    await screen.findByTestId("notes-table");
    await user.click(screen.getByTestId("note-view-2"));

    const detailModal = await screen.findByTestId("note-detail-modal");
    expect(within(detailModal).getByTestId("note-detail-visibility")).toHaveTextContent("Private");
    expect(within(detailModal).getByTestId("note-detail-body")).toHaveTextContent("Flyway migrations");

    // Transition from detail modal to edit modal
    await user.click(within(detailModal).getByTestId("note-detail-edit"));
    const formModal = await screen.findByTestId("note-form-modal");
    const titleInput = within(formModal).getByTestId("note-title-input");
    expect(titleInput).toHaveValue("Personal reflections on codebase walkthrough");

    await user.clear(titleInput);
    await user.type(titleInput, "Updated codebase reflections");
    await user.click(within(formModal).getByTestId("note-private-toggle"));
    await user.click(within(formModal).getByTestId("note-form-submit"));

    expect(await screen.findByTestId("notes-feedback")).toHaveTextContent("Note updated.");
    await waitFor(() => {
      expect(screen.getByTestId("note-title-2")).toHaveTextContent("Updated codebase reflections");
      expect(screen.getByTestId("note-visibility-2")).toHaveTextContent("Shared");
    });
  });

  it("deletes an authored note after confirmation and supports cancel", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    await screen.findByTestId("notes-table");

    // Cancel delete keeps note
    await user.click(screen.getByTestId("note-delete-1"));
    const deleteModal = await screen.findByTestId("note-delete-modal");
    expect(deleteModal).toHaveTextContent("Day 1 setup and laptop configuration");
    await user.click(within(deleteModal).getByTestId("note-delete-cancel"));
    expect(screen.queryByTestId("note-delete-modal")).not.toBeInTheDocument();
    expect(screen.getByTestId("note-row-1")).toBeInTheDocument();

    // Confirm delete removes note
    await user.click(screen.getByTestId("note-delete-1"));
    const confirmModal = await screen.findByTestId("note-delete-modal");
    await user.click(within(confirmModal).getByTestId("note-delete-confirm"));

    expect(await screen.findByTestId("notes-feedback")).toHaveTextContent("Note deleted.");
    await waitFor(() => {
      expect(screen.queryByTestId("note-row-1")).not.toBeInTheDocument();
    });
  });

  it("shows author-only controls for managers viewing recruits' shared notes and hides private notes", async () => {
    const user = userEvent.setup();
    signInAs("MANAGER");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    const table = await screen.findByTestId("notes-table");
    // Manager sees own note (id 4) and recruit's shared notes (id 1, 3), never recruit's private note (id 2).
    expect(within(table).getByTestId("note-row-4")).toBeInTheDocument();
    expect(within(table).getByTestId("note-row-1")).toBeInTheDocument();
    expect(within(table).getByTestId("note-row-3")).toBeInTheDocument();
    expect(within(table).queryByTestId("note-row-2")).not.toBeInTheDocument();

    // Own note has Edit and Delete
    expect(screen.getByTestId("note-edit-4")).toBeInTheDocument();
    expect(screen.getByTestId("note-delete-4")).toBeInTheDocument();

    // Recruit's shared note has View only, no Edit or Delete
    expect(screen.getByTestId("note-view-1")).toBeInTheDocument();
    expect(screen.queryByTestId("note-edit-1")).not.toBeInTheDocument();
    expect(screen.queryByTestId("note-delete-1")).not.toBeInTheDocument();

    // Detail modal for recruit's shared note also hides Edit and Delete
    await user.click(screen.getByTestId("note-view-1"));
    const detailModal = await screen.findByTestId("note-detail-modal");
    expect(within(detailModal).getByTestId("note-detail-author")).toHaveTextContent("Riley Recruit");
    expect(within(detailModal).queryByTestId("note-detail-edit")).not.toBeInTheDocument();
    expect(within(detailModal).queryByTestId("note-detail-delete")).not.toBeInTheDocument();
  });

  it("hides other users' private notes from admins", async () => {
    signInAs("ADMIN");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    const table = await screen.findByTestId("notes-table");
    expect(within(table).getByTestId("note-row-5")).toBeInTheDocument();
    expect(within(table).queryByTestId("note-row-2")).not.toBeInTheDocument();
    expect(within(table).queryByTestId("note-row-4")).not.toBeInTheDocument();
  });

  it("allows a newly signed-up recruit to load and create notes", async () => {
    server.use(
      http.get("*/api/v1/auth/me", () =>
        HttpResponse.json({
          id: 4,
          email: "new.recruit@onboarding.local",
          fullName: "New Recruit",
          role: "RECRUIT",
          managerId: null,
          managerName: null,
          startDate: null,
          active: true,
          mustChangePassword: false,
        }),
      ),
    );
    session.save({ accessToken: mockAccessToken(4), refreshToken: "test-refresh-new" });
    const user = userEvent.setup();
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    expect(await screen.findByTestId("notes-empty")).toHaveTextContent("No diary notes yet");

    await user.click(screen.getByTestId("notes-empty-create"));
    const modal = await screen.findByTestId("note-form-modal");
    await user.type(within(modal).getByTestId("note-title-input"), "First signup note");
    await user.type(within(modal).getByTestId("note-body-input"), "Works immediately after signup.");
    await user.click(within(modal).getByTestId("note-form-submit"));

    expect(await screen.findByTestId("notes-feedback")).toHaveTextContent("Note created.");
    expect(await screen.findByTestId("note-row-6")).toHaveTextContent("First signup note");
    expect(screen.getByTestId("note-author-6")).toHaveTextContent("New Recruit (You)");

    await user.click(screen.getByTestId("note-view-6"));
    const detailModal = await screen.findByTestId("note-detail-modal");
    expect(within(detailModal).getByTestId("note-detail-author")).toHaveTextContent("New Recruit (You)");
  });

  it("renders error state with retry and empty state when no notes exist", async () => {
    server.use(http.get("*/api/v1/notes", () => HttpResponse.error(), { once: true }));
    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/notes");
    renderWithProviders(<NotesView />);

    expect(await screen.findByTestId("notes-error")).toBeInTheDocument();

    resetNotesMocks([]);
    await user.click(screen.getByTestId("notes-retry-button"));
    expect(await screen.findByTestId("notes-empty")).toHaveTextContent("No diary notes yet");
    expect(screen.getByTestId("notes-empty-create")).toBeInTheDocument();
  });
});
