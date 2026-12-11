import { expect, type Locator, type Page } from "@playwright/test";

export class DashboardPage {
  readonly page: Page;
  readonly root: Locator;
  readonly summarySection: Locator;
  readonly summaryCards: Locator;
  readonly viewReportsLink: Locator;
  readonly recruitsSection: Locator;
  readonly recruitsTable: Locator;
  readonly recruitsEmpty: Locator;

  constructor(page: Page) {
    this.page = page;
    this.root = page.getByTestId("dashboard-page");
    this.summarySection = page.getByTestId("dashboard-summary-section");
    this.summaryCards = page.getByTestId("dashboard-summary-cards");
    this.viewReportsLink = page.getByTestId("dashboard-view-reports");
    this.recruitsSection = page.getByTestId("dashboard-recruits-section");
    this.recruitsTable = page.getByTestId("dashboard-recruits-table");
    this.recruitsEmpty = page.getByTestId("dashboard-recruits-empty");
  }

  async goto() {
    await this.page.goto("/dashboard");
    await expect(this.root).toBeVisible();
  }

  async expectSummaryLoaded() {
    await expect(this.summaryCards).toBeVisible();
  }

  statCard(id: string): Locator {
    return this.page.getByTestId(`stat-${id}`);
  }

  statValue(id: string): Locator {
    return this.page.getByTestId(`stat-${id}-value`);
  }

  recruitRow(recruitId: number): Locator {
    return this.page.getByTestId(`recruit-row-${recruitId}`);
  }

  recruitCompletion(recruitId: number): Locator {
    return this.page.getByTestId(`recruit-completion-${recruitId}`);
  }

  recruitTasks(recruitId: number): Locator {
    return this.page.getByTestId(`recruit-tasks-${recruitId}`);
  }

  recruitOverdue(recruitId: number): Locator {
    return this.page.getByTestId(`recruit-overdue-${recruitId}`);
  }

  recruitIssues(recruitId: number): Locator {
    return this.page.getByTestId(`recruit-issues-${recruitId}`);
  }
}
