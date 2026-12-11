import { expect, type Locator, type Page } from "@playwright/test";

export type IssuePriority = "LOW" | "MEDIUM" | "HIGH";
export type IssueStatus = "OPEN" | "IN_PROGRESS" | "RESOLVED" | "CLOSED";
export type TransitionAction = "start" | "resolve" | "close" | "reopen";

export type IssueFormInput = {
  title: string;
  description: string;
  priority: IssuePriority;
  taskId?: string;
};

export class IssuesPage {
  readonly page: Page;
  readonly root: Locator;
  readonly banner: Locator;
  readonly raiseButton: Locator;
  readonly statusFilter: Locator;
  readonly priorityFilter: Locator;
  readonly clearFiltersButton: Locator;
  readonly table: Locator;
  readonly emptyState: Locator;

  readonly raiseModal: Locator;
  readonly editModal: Locator;
  readonly titleInput: Locator;
  readonly descriptionInput: Locator;
  readonly prioritySelect: Locator;
  readonly taskIdInput: Locator;
  readonly formSubmit: Locator;

  readonly detailView: Locator;
  readonly detailBack: Locator;
  readonly detailBanner: Locator;
  readonly detailStatus: Locator;
  readonly detailPriority: Locator;
  readonly detailDescription: Locator;
  readonly detailResolvedAt: Locator;
  readonly statusActions: Locator;
  readonly editButton: Locator;
  readonly deleteButton: Locator;

  readonly deleteModal: Locator;
  readonly confirmDeleteButton: Locator;

  readonly commentsSection: Locator;
  readonly commentsBanner: Locator;
  readonly commentsList: Locator;
  readonly commentInput: Locator;
  readonly commentSubmit: Locator;

  constructor(page: Page) {
    this.page = page;
    this.root = page.getByTestId("issues-page");
    this.banner = page.getByTestId("issues-banner");
    this.raiseButton = page.getByTestId("raise-issue-button");
    this.statusFilter = page.getByTestId("issues-filter-status");
    this.priorityFilter = page.getByTestId("issues-filter-priority");
    this.clearFiltersButton = page.getByTestId("issues-filter-clear");
    this.table = page.getByTestId("issues-table");
    this.emptyState = page.getByTestId("issues-empty");

    this.raiseModal = page.getByTestId("raise-issue-modal");
    this.editModal = page.getByTestId("edit-issue-modal");
    this.titleInput = page.getByTestId("issue-title-input");
    this.descriptionInput = page.getByTestId("issue-description-input");
    this.prioritySelect = page.getByTestId("issue-priority-select");
    this.taskIdInput = page.getByTestId("issue-task-id-input");
    this.formSubmit = page.getByTestId("issue-form-submit");

    this.detailView = page.getByTestId("issue-detail-view");
    this.detailBack = page.getByTestId("issue-detail-back");
    this.detailBanner = page.getByTestId("issue-detail-banner");
    this.detailStatus = page.getByTestId("issue-detail-status");
    this.detailPriority = page.getByTestId("issue-detail-priority");
    this.detailDescription = page.getByTestId("issue-detail-description");
    this.detailResolvedAt = page.getByTestId("issue-detail-resolved-at");
    this.statusActions = page.getByTestId("issue-status-actions");
    this.editButton = page.getByTestId("edit-issue-button");
    this.deleteButton = page.getByTestId("delete-issue-button");

    this.deleteModal = page.getByTestId("delete-issue-modal");
    this.confirmDeleteButton = page.getByTestId("confirm-delete-issue");

    this.commentsSection = page.getByTestId("issue-comments-section");
    this.commentsBanner = page.getByTestId("comments-banner");
    this.commentsList = page.getByTestId("comments-list");
    this.commentInput = page.getByTestId("comment-body-input");
    this.commentSubmit = page.getByTestId("comment-submit");
  }

  row(issueId: number) {
    return this.page.getByTestId(`issue-row-${issueId}`);
  }

  openButton(issueId: number) {
    return this.page.getByTestId(`issue-open-${issueId}`);
  }

  rowStatus(issueId: number) {
    return this.page.getByTestId(`issue-status-${issueId}`);
  }

  rowPriority(issueId: number) {
    return this.page.getByTestId(`issue-priority-${issueId}`);
  }

  transitionButton(action: TransitionAction) {
    return this.page.getByTestId(`issue-transition-${action}`);
  }

  commentItem(commentId: number) {
    return this.page.getByTestId(`comment-item-${commentId}`);
  }

  commentBody(commentId: number) {
    return this.page.getByTestId(`comment-body-${commentId}`);
  }

  async goto() {
    await this.page.goto("/issues");
    await expect(this.root).toBeVisible();
  }

  async gotoDetail(issueId: number) {
    await this.page.goto(`/issues/${issueId}`);
    await expect(this.detailView).toBeVisible();
  }

  async raiseIssue(input: IssueFormInput): Promise<number> {
    await this.raiseButton.click();
    await expect(this.raiseModal).toBeVisible();
    await this.titleInput.fill(input.title);
    await this.descriptionInput.fill(input.description);
    await this.prioritySelect.selectOption(input.priority);
    if (input.taskId !== undefined) {
      await this.taskIdInput.fill(input.taskId);
    }

    const createResponse = this.page.waitForResponse(
      (res) => res.url().includes("/api/v1/issues") && res.request().method() === "POST" && res.status() === 201,
    );
    await this.formSubmit.click();
    const response = await createResponse;
    const created = (await response.json()) as { id: number };

    await expect(this.raiseModal).toBeHidden();
    await expect(this.banner).toHaveText("Issue raised.");
    return created.id;
  }

  async openIssue(issueId: number) {
    await this.openButton(issueId).click();
    await expect(this.detailView).toBeVisible();
  }

  async editCurrentIssue(input: IssueFormInput) {
    await this.editButton.click();
    await expect(this.editModal).toBeVisible();
    await this.titleInput.fill(input.title);
    await this.descriptionInput.fill(input.description);
    await this.prioritySelect.selectOption(input.priority);
    if (input.taskId !== undefined) {
      await this.taskIdInput.fill(input.taskId);
    }
    await this.formSubmit.click();
    await expect(this.editModal).toBeHidden();
    await expect(this.detailBanner).toHaveText("Issue updated.");
  }

  async transitionStatus(action: TransitionAction) {
    await this.transitionButton(action).click();
  }

  async addComment(body: string) {
    await this.commentInput.fill(body);
    await this.commentSubmit.click();
    await expect(this.commentsBanner).toHaveText("Comment added.");
  }

  async filterByStatus(status: IssueStatus | "") {
    await this.statusFilter.selectOption(status);
  }

  async filterByPriority(priority: IssuePriority | "") {
    await this.priorityFilter.selectOption(priority);
  }

  async clearFilters() {
    await this.clearFiltersButton.click();
  }

  async deleteCurrentIssue() {
    await this.deleteButton.click();
    await expect(this.deleteModal).toBeVisible();
    await this.confirmDeleteButton.click();
    await expect(this.deleteModal).toBeHidden();
    await expect(this.banner).toHaveText("Issue deleted.");
  }
}
