import { expect, type Locator, type Page } from "@playwright/test";

export const COMMON_NAV = ["dashboard", "tasks", "issues", "feedback", "notes", "profile"] as const;
export const MANAGER_NAV = ["reports", "users"] as const;

export class AppShell {
  readonly page: Page;
  readonly header: Locator;
  readonly title: Locator;
  readonly nav: Locator;
  readonly menuToggle: Locator;
  readonly userRole: Locator;
  readonly signOut: Locator;
  readonly apiStatus: Locator;

  constructor(page: Page) {
    this.page = page;
    this.header = page.getByTestId("app-header");
    this.title = page.getByTestId("app-title");
    this.nav = page.getByTestId("app-nav");
    this.menuToggle = page.getByTestId("nav-menu-toggle");
    this.userRole = page.getByTestId("nav-user-role");
    this.signOut = page.getByTestId("nav-sign-out");
    this.apiStatus = page.getByTestId("api-status");
  }

  navLink(name: string) {
    return this.page.getByTestId(`nav-${name}`);
  }

  /** On narrow viewports the navigation sits behind the menu button. */
  async openMenu() {
    if (await this.menuToggle.isVisible()) {
      await this.menuToggle.click();
      await expect(this.nav).toBeVisible();
    }
  }

  async expectSignedInAs(role: string) {
    await expect(this.page).toHaveURL(/\/dashboard$/);
    await this.openMenu();
    await expect(this.userRole).toHaveText(role);
  }

  async signOutAndExpectLogin() {
    await this.signOut.click();
    await expect(this.page).toHaveURL(/\/login$/);
    await expect(this.page.getByTestId("login-form")).toBeVisible();
  }
}
