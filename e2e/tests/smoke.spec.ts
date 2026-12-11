import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";
import { HomePage } from "../pages/home.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

test.describe("Bootstrap smoke", { tag: "@smoke" }, () => {
  test("TC-SMOKE-001 app shell renders and shows the live backend health", async ({ page }) => {
    const home = new HomePage(page);
    await home.goto();

    await expect(home.header).toBeVisible();
    await expect(home.title).toBeVisible();
    await expect(home.heading).toBeVisible();
    await expect(home.apiStatusCard).toBeVisible();
    await home.expectBackendUp();
  });

  test("TC-SMOKE-002 health endpoint is public", async ({ request }) => {
    const response = await request.get(`${BACKEND_URL}/api/health`);
    expect(response.status()).toBe(200);
    expect(await response.json()).toEqual({ status: "UP" });
  });

  test("TC-SMOKE-003 protected endpoint rejects anonymous requests", async ({ request }) => {
    const response = await request.get(`${BACKEND_URL}/api/ping`);
    expect(response.status()).toBe(401);
    expect(response.headers()["content-type"]).toContain("application/problem+json");
  });

  test("TC-SMOKE-004 home page has no serious accessibility violations", async ({ page }) => {
    const home = new HomePage(page);
    await home.goto();
    await home.expectBackendUp();

    const results = await new AxeBuilder({ page }).analyze();
    const serious = results.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious).toEqual([]);
  });
});
