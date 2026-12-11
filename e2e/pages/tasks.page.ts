import { expect, type Locator, type Page } from "@playwright/test";

export type TaskCategory =
  | "ORIENTATION"
  | "TRAINING"
  | "ACCESS_SETUP"
  | "DOCUMENTATION"
  | "MEETING"
  | "PROJECT"
  | "OTHER";

export type TaskStatus = "TODO" | "IN_PROGRESS" | "BLOCKED" | "DONE";

export type TaskFormInput = {
  recruitLabel?: string;
  title: string;
  category?: TaskCategory;
  dueDate?: string;
  description?: string;
};

export class TasksPage {
  readonly page: Page;
  readonly root: Locator;
  readonly createButton: Locator;
  readonly feedback: Locator;
  readonly filtersCard: Locator;
  readonly statusFilter: Locator;
  readonly categoryFilter: Locator;
  readonly recruitFilter: Locator;
  readonly overdueFilter: Locator;
  readonly clearFiltersButton: Locator;
  readonly table: Locator;
  readonly emptyState: Locator;
  readonly formModal: Locator;
  readonly formRecruit: Locator;
  readonly formTitle: Locator;
  readonly formCategory: Locator;
  readonly formDueDate: Locator;
  readonly formDescription: Locator;
  readonly formSubmit: Locator;
  readonly formCancel: Locator;
  readonly deleteModal: Locator;
  readonly deleteConfirm: Locator;
  readonly deleteCancel: Locator;

  constructor(page: Page) {
    this.page = page;
    this.root = page.getByTestId("tasks-page");
    this.createButton = page.getByTestId("tasks-create-button");
    this.feedback = page.getByTestId("tasks-feedback");
    this.filtersCard = page.getByTestId("tasks-filters");
    this.statusFilter = page.getByTestId("tasks-filter-status");
    this.categoryFilter = page.getByTestId("tasks-filter-category");
    this.recruitFilter = page.getByTestId("tasks-filter-recruit");
    this.overdueFilter = page.getByTestId("tasks-filter-overdue");
    this.clearFiltersButton = page.getByTestId("tasks-filter-clear");
    this.table = page.getByTestId("tasks-table");
    this.emptyState = page.getByTestId("tasks-empty");
    this.formModal = page.getByTestId("task-form-modal");
    this.formRecruit = page.getByTestId("task-form-recruit");
    this.formTitle = page.getByTestId("task-form-title");
    this.formCategory = page.getByTestId("task-form-category");
    this.formDueDate = page.getByTestId("task-form-due-date");
    this.formDescription = page.getByTestId("task-form-description");
    this.formSubmit = page.getByTestId("task-form-submit");
    this.formCancel = page.getByTestId("task-form-cancel");
    this.deleteModal = page.getByTestId("task-delete-modal");
    this.deleteConfirm = page.getByTestId("task-delete-confirm");
    this.deleteCancel = page.getByTestId("task-delete-cancel");
  }

  async goto() {
    await this.page.goto("/tasks");
    await expect(this.root).toBeVisible();
    await expect(this.table.or(this.emptyState)).toBeVisible();
  }

  row(id: number) {
    return this.page.getByTestId(`task-row-${id}`);
  }

  titleCell(id: number) {
    return this.page.getByTestId(`task-title-${id}`);
  }

  descriptionCell(id: number) {
    return this.page.getByTestId(`task-description-${id}`);
  }

  recruitCell(id: number) {
    return this.page.getByTestId(`task-recruit-${id}`);
  }

  categoryBadge(id: number) {
    return this.page.getByTestId(`task-category-${id}`);
  }

  statusBadge(id: number) {
    return this.page.getByTestId(`task-status-${id}`);
  }

  dueDateCell(id: number) {
    return this.page.getByTestId(`task-due-date-${id}`);
  }

  overdueBadge(id: number) {
    return this.page.getByTestId(`task-overdue-${id}`);
  }

  actionButton(id: number, action: "start" | "block" | "done" | "reopen") {
    return this.page.getByTestId(`task-action-${action}-${id}`);
  }

  editButton(id: number) {
    return this.page.getByTestId(`task-edit-${id}`);
  }

  deleteButton(id: number) {
    return this.page.getByTestId(`task-delete-${id}`);
  }

  async createTask(input: TaskFormInput): Promise<number> {
    await this.createButton.click();
    await expect(this.formModal).toBeVisible();

    if (input.recruitLabel) {
      await expect(this.formRecruit.getByRole("option", { name: input.recruitLabel })).toBeAttached();
      await this.formRecruit.selectOption({ label: input.recruitLabel });
    }
    await this.formTitle.fill(input.title);
    if (input.category) {
      await this.formCategory.selectOption(input.category);
    }
    if (input.dueDate !== undefined) {
      await this.formDueDate.fill(input.dueDate);
    }
    if (input.description !== undefined) {
      await this.formDescription.fill(input.description);
    }

    const responsePromise = this.page.waitForResponse(
      (res) => res.url().endsWith("/api/v1/tasks") && res.request().method() === "POST" && res.status() === 201,
    );
    await this.formSubmit.click();
    const response = await responsePromise;
    const created = (await response.json()) as { id: number };
    await expect(this.formModal).toBeHidden();
    return created.id;
  }

  async editTask(id: number, input: Omit<TaskFormInput, "recruitLabel">) {
    await this.editButton(id).click();
    await expect(this.formModal).toBeVisible();

    await this.formTitle.fill(input.title);
    if (input.category) {
      await this.formCategory.selectOption(input.category);
    }
    if (input.dueDate !== undefined) {
      await this.formDueDate.fill(input.dueDate);
    }
    if (input.description !== undefined) {
      await this.formDescription.fill(input.description);
    }

    const responsePromise = this.page.waitForResponse(
      (res) => res.url().endsWith(`/api/v1/tasks/${id}`) && res.request().method() === "PUT" && res.status() === 200,
    );
    await this.formSubmit.click();
    await responsePromise;
    await expect(this.formModal).toBeHidden();
  }

  async deleteTask(id: number) {
    await this.deleteButton(id).click();
    await expect(this.deleteModal).toBeVisible();

    const responsePromise = this.page.waitForResponse(
      (res) =>
        res.url().endsWith(`/api/v1/tasks/${id}`) && res.request().method() === "DELETE" && res.status() === 204,
    );
    await this.deleteConfirm.click();
    await responsePromise;
    await expect(this.deleteModal).toBeHidden();
  }

  async transitionTask(id: number, action: "start" | "block" | "done" | "reopen") {
    const responsePromise = this.page.waitForResponse(
      (res) =>
        res.url().endsWith(`/api/v1/tasks/${id}/status`) && res.request().method() === "PATCH" && res.status() === 200,
    );
    await this.actionButton(id, action).click();
    await responsePromise;
  }

  async filterByStatus(status: TaskStatus | "") {
    await this.statusFilter.selectOption(status);
  }

  async filterByCategory(category: TaskCategory | "") {
    await this.categoryFilter.selectOption(category);
  }

  async filterByRecruit(recruitLabel: string) {
    await expect(this.recruitFilter.getByRole("option", { name: recruitLabel })).toBeAttached();
    await this.recruitFilter.selectOption({ label: recruitLabel });
  }

  async setOverdueOnly(checked: boolean) {
    if (checked) {
      await this.overdueFilter.check();
    } else {
      await this.overdueFilter.uncheck();
    }
  }

  async clearFilters() {
    await this.clearFiltersButton.click();
  }
}
