import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";
import { AppShell, COMMON_NAV, MANAGER_NAV } from "../pages/app-shell.page";
import { LoginPage } from "../pages/login.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

test.describe("Auth and app shell smoke", { tag: "@smoke" }, () => {
  test("TC-SMOKE-001 anonymous visitor is sent to the login page", async ({ page }) => {
    await page.goto("/dashboard");
    await expect(page).toHaveURL(/\/login\?next=%2Fdashboard$/);
    await expect(page.getByTestId("login-form")).toBeVisible();
    await expect(new AppShell(page).nav).toHaveCount(0);
  });

  test("TC-SMOKE-002 health endpoint is public", async ({ request }) => {
    const response = await request.get(`${BACKEND_URL}/api/health`);
    expect(response.status()).toBe(200);
    expect(await response.json()).toEqual({ status: "UP" });
  });

  test("TC-SMOKE-003 protected endpoint rejects anonymous requests", async ({ request }) => {
    const response = await request.get(`${BACKEND_URL}/api/v1/auth/me`);
    expect(response.status()).toBe(401);
    expect(response.headers()["content-type"]).toContain("application/problem+json");
  });

  test("TC-SMOKE-004 recruit logs in, sees recruit navigation and signs out", async ({ page }) => {
    const shell = new AppShell(page);
    await new LoginPage(page).loginAs("recruit");

    await shell.expectSignedInAs("RECRUIT");
    await expect(shell.apiStatus).toHaveText("UP");
    for (const name of COMMON_NAV) await expect(shell.navLink(name)).toBeVisible();
    for (const name of MANAGER_NAV) await expect(shell.navLink(name)).toHaveCount(0);

    await shell.signOutAndExpectLogin();
    await page.goto("/profile");
    await expect(page).toHaveURL(/\/login\?next=%2Fprofile$/);
  });

  test("TC-SMOKE-005 manager sees manager navigation", async ({ page }) => {
    const shell = new AppShell(page);
    await new LoginPage(page).loginAs("manager");

    await shell.expectSignedInAs("MANAGER");
    for (const name of [...COMMON_NAV, ...MANAGER_NAV]) await expect(shell.navLink(name)).toBeVisible();
    await shell.navLink("reports").click();
    await expect(page).toHaveURL(/\/reports$/);
    await expect(page.getByTestId("reports-page")).toBeVisible();
  });

  test("TC-SMOKE-006 login page has no serious accessibility violations", async ({ page }) => {
    await new LoginPage(page).goto();
    const results = await new AxeBuilder({ page }).analyze();
    const serious = results.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious).toEqual([]);
  });
});
