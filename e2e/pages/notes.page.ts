import { expect, type Locator, type Page } from "@playwright/test";

export type NoteFormInput = {
  entryDate?: string;
  title: string;
  body: string;
  isPrivate?: boolean;
};

export type NoteFilterInput = {
  q?: string;
  from?: string;
  to?: string;
};

export class NotesPage {
  readonly page: Page;
  readonly root: Locator;
  readonly newButton: Locator;
  readonly feedback: Locator;
  readonly filters: Locator;
  readonly searchInput: Locator;
  readonly fromInput: Locator;
  readonly toInput: Locator;
  readonly applyFiltersButton: Locator;
  readonly clearFiltersButton: Locator;
  readonly table: Locator;
  readonly emptyState: Locator;
  readonly emptyClearButton: Locator;

  readonly formModal: Locator;
  readonly entryDateInput: Locator;
  readonly titleInput: Locator;
  readonly bodyInput: Locator;
  readonly privateToggle: Locator;
  readonly privacyHint: Locator;
  readonly formCancel: Locator;
  readonly formSubmit: Locator;
  readonly formError: Locator;

  readonly detailModal: Locator;
  readonly detailVisibility: Locator;
  readonly detailDate: Locator;
  readonly detailAuthor: Locator;
  readonly detailBody: Locator;
  readonly detailEdit: Locator;
  readonly detailDelete: Locator;
  readonly detailClose: Locator;

  readonly deleteModal: Locator;
  readonly deleteCancel: Locator;
  readonly deleteConfirm: Locator;

  constructor(page: Page) {
    this.page = page;
    this.root = page.getByTestId("notes-page");
    this.newButton = page.getByTestId("notes-new-button");
    this.feedback = page.getByTestId("notes-feedback");
    this.filters = page.getByTestId("notes-filters");
    this.searchInput = page.getByTestId("notes-search-input");
    this.fromInput = page.getByTestId("notes-from-input");
    this.toInput = page.getByTestId("notes-to-input");
    this.applyFiltersButton = page.getByTestId("notes-filter-apply");
    this.clearFiltersButton = page.getByTestId("notes-filter-clear");
    this.table = page.getByTestId("notes-table");
    this.emptyState = page.getByTestId("notes-empty");
    this.emptyClearButton = page.getByTestId("notes-empty-clear");

    this.formModal = page.getByTestId("note-form-modal");
    this.entryDateInput = page.getByTestId("note-entry-date-input");
    this.titleInput = page.getByTestId("note-title-input");
    this.bodyInput = page.getByTestId("note-body-input");
    this.privateToggle = page.getByTestId("note-private-toggle");
    this.privacyHint = page.getByTestId("note-privacy-hint");
    this.formCancel = page.getByTestId("note-form-cancel");
    this.formSubmit = page.getByTestId("note-form-submit");
    this.formError = page.getByTestId("note-form-error");

    this.detailModal = page.getByTestId("note-detail-modal");
    this.detailVisibility = page.getByTestId("note-detail-visibility");
    this.detailDate = page.getByTestId("note-detail-date");
    this.detailAuthor = page.getByTestId("note-detail-author");
    this.detailBody = page.getByTestId("note-detail-body");
    this.detailEdit = page.getByTestId("note-detail-edit");
    this.detailDelete = page.getByTestId("note-detail-delete");
    this.detailClose = page.getByTestId("note-detail-close");

    this.deleteModal = page.getByTestId("note-delete-modal");
    this.deleteCancel = page.getByTestId("note-delete-cancel");
    this.deleteConfirm = page.getByTestId("note-delete-confirm");
  }

  async goto() {
    await this.page.goto("/notes");
    await expect(this.root).toBeVisible();
  }

  noteRow(id: number) {
    return this.page.getByTestId(`note-row-${id}`);
  }

  noteDate(id: number) {
    return this.page.getByTestId(`note-date-${id}`);
  }

  noteTitle(id: number) {
    return this.page.getByTestId(`note-title-${id}`);
  }

  noteVisibility(id: number) {
    return this.page.getByTestId(`note-visibility-${id}`);
  }

  noteAuthor(id: number) {
    return this.page.getByTestId(`note-author-${id}`);
  }

  noteViewButton(id: number) {
    return this.page.getByTestId(`note-view-${id}`);
  }

  noteEditButton(id: number) {
    return this.page.getByTestId(`note-edit-${id}`);
  }

  noteDeleteButton(id: number) {
    return this.page.getByTestId(`note-delete-${id}`);
  }

  rowByTitle(title: string) {
    return this.table.getByRole("row").filter({
      has: this.page.getByRole("button", { name: title, exact: true }),
    });
  }

  async openNewNoteModal() {
    await this.newButton.click();
    await expect(this.formModal).toBeVisible();
  }

  async fillAndSubmitForm(input: NoteFormInput) {
    if (input.entryDate !== undefined) {
      await this.entryDateInput.fill(input.entryDate);
    }
    await this.titleInput.fill(input.title);
    await this.bodyInput.fill(input.body);
    if (input.isPrivate !== undefined) {
      const checked = await this.privateToggle.isChecked();
      if (checked !== input.isPrivate) {
        await this.privateToggle.click();
      }
    }
    await this.formSubmit.click();
    await expect(this.formModal).toHaveCount(0);
  }

  async createNote(input: NoteFormInput): Promise<number> {
    await this.openNewNoteModal();
    const responsePromise = this.page.waitForResponse(
      (res) => res.url().includes("/api/v1/notes") && res.request().method() === "POST",
    );
    await this.fillAndSubmitForm(input);
    const response = await responsePromise;
    expect(response.status()).toBe(201);
    const created = (await response.json()) as { id: number };
    await expect(this.feedback).toContainText("Note created.");
    return created.id;
  }

  async editNote(id: number, input: NoteFormInput) {
    await this.noteEditButton(id).click();
    await expect(this.formModal).toBeVisible();
    await this.fillAndSubmitForm(input);
    await expect(this.feedback).toContainText("Note updated.");
  }

  async deleteNote(id: number) {
    await this.noteDeleteButton(id).click();
    await expect(this.deleteModal).toBeVisible();
    await this.deleteConfirm.click();
    await expect(this.deleteModal).toHaveCount(0);
    await expect(this.feedback).toContainText("Note deleted.");
  }

  async applyFilters({ q = "", from = "", to = "" }: NoteFilterInput) {
    await this.searchInput.fill(q);
    await this.fromInput.fill(from);
    await this.toInput.fill(to);
    await this.applyFiltersButton.click();
  }

  async clearFilters() {
    await this.clearFiltersButton.click();
  }
}
