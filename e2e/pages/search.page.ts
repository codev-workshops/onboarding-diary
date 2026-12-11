import { expect, type Locator, type Page } from "@playwright/test";

export type SearchEntityType = "TASK" | "ISSUE" | "FEEDBACK" | "NOTE";
export type SearchChipType = "ALL" | SearchEntityType;

export class SearchPage {
  readonly page: Page;

  // Top-bar global search box
  readonly globalContainer: Locator;
  readonly globalInput: Locator;
  readonly globalPopover: Locator;
  readonly globalHint: Locator;
  readonly globalEmpty: Locator;
  readonly globalError: Locator;
  readonly globalViewAll: Locator;

  // Full /search page
  readonly root: Locator;
  readonly filters: Locator;
  readonly queryInput: Locator;
  readonly fromInput: Locator;
  readonly toInput: Locator;
  readonly clearButton: Locator;
  readonly dateError: Locator;
  readonly promptState: Locator;
  readonly emptyState: Locator;
  readonly emptyClearButton: Locator;
  readonly errorAlert: Locator;
  readonly retryButton: Locator;
  readonly totalCount: Locator;

  constructor(page: Page) {
    this.page = page;

    this.globalContainer = page.getByTestId("global-search-container");
    this.globalInput = page.getByTestId("global-search-input");
    this.globalPopover = page.getByTestId("global-search-popover");
    this.globalHint = page.getByTestId("global-search-hint");
    this.globalEmpty = page.getByTestId("global-search-empty");
    this.globalError = page.getByTestId("global-search-error");
    this.globalViewAll = page.getByTestId("global-search-view-all");

    this.root = page.getByTestId("search-page");
    this.filters = page.getByTestId("search-filters");
    this.queryInput = page.getByTestId("search-page-input");
    this.fromInput = page.getByTestId("search-filter-from");
    this.toInput = page.getByTestId("search-filter-to");
    this.clearButton = page.getByTestId("search-filter-clear");
    this.dateError = page.getByTestId("search-date-error");
    this.promptState = page.getByTestId("search-prompt-state");
    this.emptyState = page.getByTestId("search-empty");
    this.emptyClearButton = page.getByTestId("search-empty-clear");
    this.errorAlert = page.getByTestId("search-error");
    this.retryButton = page.getByTestId("search-retry");
    this.totalCount = page.getByTestId("search-total-count");
  }

  async goto(params?: { q?: string; types?: SearchEntityType[]; from?: string; to?: string }) {
    const query = new URLSearchParams();
    if (params?.q) query.set("q", params.q);
    if (params?.types && params.types.length > 0) query.set("types", params.types.join(","));
    if (params?.from) query.set("from", params.from);
    if (params?.to) query.set("to", params.to);
    const qs = query.toString();
    await this.page.goto(qs ? `/search?${qs}` : "/search");
    await expect(this.root).toBeVisible();
  }

  async searchInTopBar(query: string) {
    await this.globalInput.click();
    await this.globalInput.fill(query);
    await expect(this.globalPopover).toBeVisible();
  }

  globalChip(type: SearchChipType): Locator {
    return this.globalPopover.getByTestId(`search-chip-${type}`);
  }

  globalGroup(type: SearchEntityType): Locator {
    return this.globalPopover.getByTestId(`search-group-${type}`);
  }

  globalHit(type: SearchEntityType, id: number): Locator {
    return this.globalPopover.getByTestId(`search-hit-${type}-${id}`);
  }

  globalHighlights(): Locator {
    return this.globalPopover.locator('mark[data-testid="search-highlight"]');
  }

  typeCheckbox(type: SearchEntityType): Locator {
    return this.root.getByTestId(`search-filter-type-${type}`);
  }

  group(type: SearchEntityType): Locator {
    return this.root.getByTestId(`search-group-${type}`);
  }

  groupCount(type: SearchEntityType): Locator {
    return this.root.getByTestId(`search-group-count-${type}`);
  }

  hit(type: SearchEntityType, id: number): Locator {
    return this.root.getByTestId(`search-hit-${type}-${id}`);
  }

  highlights(): Locator {
    return this.root.locator('mark[data-testid="search-highlight"]');
  }

  async setDateRange(from: string, to: string) {
    await this.fromInput.fill(from);
    await this.toInput.fill(to);
  }
}
