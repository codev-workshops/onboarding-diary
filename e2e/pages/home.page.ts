import { expect, type Locator, type Page } from "@playwright/test";

export class HomePage {
  readonly page: Page;
  readonly header: Locator;
  readonly title: Locator;
  readonly main: Locator;
  readonly heading: Locator;
  readonly apiStatusCard: Locator;
  readonly apiStatus: Locator;

  constructor(page: Page) {
    this.page = page;
    this.header = page.getByTestId("app-header");
    this.title = page.getByTestId("app-title");
    this.main = page.getByTestId("app-main");
    this.heading = page.getByRole("heading", { level: 1 });
    this.apiStatusCard = page.getByTestId("api-status-card");
    this.apiStatus = page.getByTestId("api-status");
  }

  async goto() {
    await this.page.goto("/");
  }

  async expectBackendUp() {
    await expect(this.apiStatus).toHaveText("UP");
  }
}
