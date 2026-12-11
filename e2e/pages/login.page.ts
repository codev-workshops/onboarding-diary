import { expect, type Locator, type Page } from "@playwright/test";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";

export class LoginPage {
  readonly page: Page;
  readonly form: Locator;
  readonly email: Locator;
  readonly password: Locator;
  readonly submit: Locator;
  readonly error: Locator;

  constructor(page: Page) {
    this.page = page;
    this.form = page.getByTestId("login-form");
    this.email = page.getByTestId("login-email");
    this.password = page.getByTestId("login-password");
    this.submit = page.getByTestId("login-submit");
    this.error = page.getByTestId("login-error");
  }

  async goto() {
    await this.page.goto("/login");
    await expect(this.form).toBeVisible();
  }

  async login(email: string, password: string) {
    await this.email.fill(email);
    await this.password.fill(password);
    await this.submit.click();
  }

  async loginAs(account: AccountName) {
    await this.goto();
    await this.login(ACCOUNTS[account].email, DEV_PASSWORD);
  }
}
