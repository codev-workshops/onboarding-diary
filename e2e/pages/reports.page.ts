import { expect, type Download, type Locator, type Page } from "@playwright/test";

export type ReportTabId = "recruit-progress" | "tasks" | "issues" | "feedback";

export class ReportsPage {
  readonly page: Page;
  readonly root: Locator;
  readonly accessDenied: Locator;
  readonly exportCsvButton: Locator;
  readonly exportStatus: Locator;
  readonly exportError: Locator;
  readonly filterBar: Locator;
  readonly fromInput: Locator;
  readonly toInput: Locator;
  readonly recruitSelect: Locator;
  readonly resetFiltersButton: Locator;
  readonly emptyState: Locator;
  readonly emptyResetButton: Locator;
  readonly tabs: Locator;

  constructor(page: Page) {
    this.page = page;
    this.root = page.getByTestId("reports-page");
    this.accessDenied = page.getByTestId("access-denied");
    this.exportCsvButton = page.getByTestId("report-export-csv");
    this.exportStatus = page.getByTestId("report-export-status");
    this.exportError = page.getByTestId("report-export-error");
    this.filterBar = page.getByTestId("reports-filter-bar");
    this.fromInput = page.getByTestId("report-filter-from");
    this.toInput = page.getByTestId("report-filter-to");
    this.recruitSelect = page.getByTestId("report-filter-recruit");
    this.resetFiltersButton = page.getByTestId("report-filter-reset");
    this.emptyState = page.getByTestId("report-empty");
    this.emptyResetButton = page.getByTestId("report-empty-reset");
    this.tabs = page.getByTestId("reports-tabs");
  }

  async goto(query?: string) {
    await this.page.goto(query ? `/reports?${query}` : "/reports");
  }

  tab(id: ReportTabId): Locator {
    return this.page.getByTestId(`reports-tabs-${id}`);
  }

  table(id: ReportTabId): Locator {
    return this.page.getByTestId(`report-table-${id}`);
  }

  async selectTab(id: ReportTabId) {
    const tabLocator = this.tab(id);
    await tabLocator.click();
    await expect(tabLocator).toHaveAttribute("aria-selected", "true");
  }

  async setDateRange(from: string, to?: string) {
    await this.fromInput.fill(from);
    if (to !== undefined) {
      await this.toInput.fill(to);
    }
  }

  async selectRecruit(recruitId: number | string) {
    await this.recruitSelect.selectOption(String(recruitId));
  }

  async resetFilters() {
    await this.resetFiltersButton.click();
  }

  async exportCsv(): Promise<Download> {
    const [download] = await Promise.all([this.page.waitForEvent("download"), this.exportCsvButton.click()]);
    return download;
  }
}
