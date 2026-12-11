import { randomUUID } from "node:crypto";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { ACCOUNTS, DEV_PASSWORD } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { LoginPage } from "../pages/login.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";
const XSS_SCRIPT_PAYLOAD = "<script>window.__xss=1</script>";
const XSS_IMG_PAYLOAD = "<img src=x onerror=alert(1)>";

interface AuthPayload {
  accessToken: string;
  refreshToken: string;
  user: { id: number; email: string; role: string };
}

function uniqueEmail(prefix = "secv2"): string {
  return `${prefix}-${randomUUID()}@example.test`;
}

function bearer(token: string) {
  return { Authorization: `Bearer ${token}` };
}

async function apiLogin(request: APIRequestContext, email: string, password = DEV_PASSWORD): Promise<AuthPayload> {
  const res = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email, password },
  });
  expect(res.status()).toBe(200);
  return (await res.json()) as AuthPayload;
}

async function createManager(
  request: APIRequestContext,
  adminToken: string,
  fullName: string,
): Promise<{ id: number; email: string }> {
  const email = uniqueEmail("manager");
  const res = await request.post(`${BACKEND_URL}/api/v1/users`, {
    headers: bearer(adminToken),
    data: {
      email,
      fullName,
      role: "MANAGER",
      temporaryPassword: DEV_PASSWORD,
    },
  });
  expect(res.status()).toBe(201);
  return (await res.json()) as { id: number; email: string };
}

async function createRecruitWithManager(
  request: APIRequestContext,
  adminToken: string,
  fullName: string,
  managerId: number,
): Promise<{ id: number; email: string; auth: AuthPayload }> {
  const email = uniqueEmail("recruit");
  const signupRes = await request.post(`${BACKEND_URL}/api/v1/auth/signup`, {
    data: { email, password: DEV_PASSWORD, fullName },
  });
  expect(signupRes.status()).toBe(201);
  const signedUp = (await signupRes.json()) as AuthPayload;

  const assignRes = await request.put(`${BACKEND_URL}/api/v1/users/${signedUp.user.id}/manager`, {
    headers: bearer(adminToken),
    data: { managerId },
  });
  expect(assignRes.status()).toBe(200);

  const auth = await apiLogin(request, email);
  return { id: signedUp.user.id, email, auth };
}

test.describe("Security V2: anonymous feedback, search privacy, and XSS escaping", { tag: ["@security", "@regression"] }, () => {
  test("TC-SEC-112 V2 auth gates reject unauthenticated and unauthorized calls with problem+json", async ({
    request,
  }) => {
    const unauthSearch = await request.get(`${BACKEND_URL}/api/v1/search?q=onboarding`);
    expect(unauthSearch.status()).toBe(401);
    expect(unauthSearch.headers()["content-type"]).toContain("application/problem+json");

    const unauthSummary = await request.get(`${BACKEND_URL}/api/v1/feedback/anonymous-summary`);
    expect(unauthSummary.status()).toBe(401);
    expect(unauthSummary.headers()["content-type"]).toContain("application/problem+json");

    const recruit = await apiLogin(request, ACCOUNTS.recruit.email);
    const recruitSummary = await request.get(`${BACKEND_URL}/api/v1/feedback/anonymous-summary`, {
      headers: bearer(recruit.accessToken),
    });
    expect(recruitSummary.status()).toBe(403);
    expect(recruitSummary.headers()["content-type"]).toContain("application/problem+json");
  });

  test("TC-SEC-113 XSS payloads in search query and matched task/note/feedback render escaped in /search UI and top-bar popover", async ({
    page,
    request,
  }) => {
    const admin = await apiLogin(request, ACCOUNTS.admin.email);
    const manager = await createManager(request, admin.accessToken, "XSS Search Manager");
    const recruit = await createRecruitWithManager(request, admin.accessToken, "XSS Search Recruit", manager.id);

    const taskRes = await request.post(`${BACKEND_URL}/api/v1/tasks`, {
      headers: bearer(recruit.auth.accessToken),
      data: {
        title: `Task ${XSS_SCRIPT_PAYLOAD}`,
        description: `Details ${XSS_IMG_PAYLOAD}`,
        category: "ACCESS_SETUP",
      },
    });
    expect(taskRes.status()).toBe(201);
    const task = (await taskRes.json()) as { id: number };

    const noteRes = await request.post(`${BACKEND_URL}/api/v1/notes`, {
      headers: bearer(recruit.auth.accessToken),
      data: {
        title: `Note ${XSS_IMG_PAYLOAD}`,
        body: `Body ${XSS_SCRIPT_PAYLOAD}`,
        isPrivate: false,
      },
    });
    expect(noteRes.status()).toBe(201);
    const note = (await noteRes.json()) as { id: number };

    const feedbackRes = await request.post(`${BACKEND_URL}/api/v1/feedback`, {
      headers: bearer(recruit.auth.accessToken),
      data: {
        recipientId: manager.id,
        rating: 4,
        body: `Feedback ${XSS_SCRIPT_PAYLOAD} ${XSS_IMG_PAYLOAD}`,
        anonymous: false,
      },
    });
    expect(feedbackRes.status()).toBe(201);
    const feedback = (await feedbackRes.json()) as { id: number };

    let dialogCount = 0;
    page.on("dialog", async (dialog) => {
      dialogCount += 1;
      await dialog.dismiss();
    });

    const loginPage = new LoginPage(page);
    await loginPage.goto();
    await loginPage.login(recruit.email, DEV_PASSWORD);
    await new AppShell(page).expectSignedInAs("RECRUIT");

    // 1. Top-bar global search popover with <script> payload
    const topSearchInput = page.getByTestId("global-search-input");
    await topSearchInput.fill(XSS_SCRIPT_PAYLOAD);

    const popover = page.getByTestId("global-search-popover");
    await expect(popover).toBeVisible();
    await expect(popover.getByTestId(`search-hit-TASK-${task.id}`)).toBeVisible();
    await expect(popover.getByTestId(`search-hit-NOTE-${note.id}`)).toBeVisible();
    await expect(popover.getByTestId(`search-hit-FEEDBACK-${feedback.id}`)).toBeVisible();
    await expect(popover.getByTestId(`search-hit-TASK-${task.id}`)).toContainText(XSS_SCRIPT_PAYLOAD);
    await expect(popover.getByTestId(`search-hit-NOTE-${note.id}`)).toContainText(XSS_SCRIPT_PAYLOAD);
    await expect(popover.getByTestId(`search-hit-FEEDBACK-${feedback.id}`)).toContainText(XSS_SCRIPT_PAYLOAD);
    await expect(popover.locator("script")).toHaveCount(0);
    await expect(popover.locator("img")).toHaveCount(0);

    // 2. Top-bar global search popover with <img onerror> payload
    await topSearchInput.fill(XSS_IMG_PAYLOAD);
    await expect(popover.getByTestId(`search-hit-TASK-${task.id}`)).toBeVisible();
    await expect(popover.getByTestId(`search-hit-NOTE-${note.id}`)).toBeVisible();
    await expect(popover.getByTestId(`search-hit-FEEDBACK-${feedback.id}`)).toBeVisible();
    await expect(popover.getByTestId(`search-hit-NOTE-${note.id}`)).toContainText(XSS_IMG_PAYLOAD);
    await expect(popover.getByTestId(`search-hit-FEEDBACK-${feedback.id}`)).toContainText(XSS_IMG_PAYLOAD);
    await expect(popover.locator("script")).toHaveCount(0);
    await expect(popover.locator("img")).toHaveCount(0);

    // 3. Full /search page with <script> payload in URL query and matched records
    await page.goto(`/search?q=${encodeURIComponent(XSS_SCRIPT_PAYLOAD)}`);
    const searchPage = page.getByTestId("search-page");
    await expect(searchPage).toBeVisible();
    await expect(page.getByTestId("search-total-count")).toContainText(XSS_SCRIPT_PAYLOAD);
    await expect(searchPage.getByTestId(`search-hit-TASK-${task.id}`)).toContainText(XSS_SCRIPT_PAYLOAD);
    await expect(searchPage.getByTestId(`search-hit-NOTE-${note.id}`)).toContainText(XSS_SCRIPT_PAYLOAD);
    await expect(searchPage.getByTestId(`search-hit-FEEDBACK-${feedback.id}`)).toContainText(XSS_SCRIPT_PAYLOAD);
    await expect(searchPage.locator("script")).toHaveCount(0);
    await expect(searchPage.locator("img")).toHaveCount(0);

    // 4. Full /search page with <img onerror> payload in URL query and matched records
    await page.goto(`/search?q=${encodeURIComponent(XSS_IMG_PAYLOAD)}`);
    await expect(page.getByTestId("search-total-count")).toContainText(XSS_IMG_PAYLOAD);
    await expect(searchPage.getByTestId(`search-hit-TASK-${task.id}`)).toContainText(XSS_IMG_PAYLOAD);
    await expect(searchPage.getByTestId(`search-hit-NOTE-${note.id}`)).toContainText(XSS_IMG_PAYLOAD);
    await expect(searchPage.getByTestId(`search-hit-FEEDBACK-${feedback.id}`)).toContainText(XSS_IMG_PAYLOAD);
    await expect(searchPage.locator("script")).toHaveCount(0);
    await expect(searchPage.locator("img")).toHaveCount(0);

    // 5. Unmatched XSS query in /search renders escaped in the empty state
    const unmatchedXss = `${XSS_SCRIPT_PAYLOAD}-nomatch`;
    await page.goto(`/search?q=${encodeURIComponent(unmatchedXss)}`);
    await expect(page.getByTestId("search-empty")).toBeVisible();
    await expect(page.getByTestId("search-empty")).toContainText("No matching results");
    await expect(page.getByTestId("search-empty")).toContainText(unmatchedXss);
    await expect(searchPage.locator("script")).toHaveCount(0);
    await expect(searchPage.locator("img")).toHaveCount(0);

    // Zero script execution and zero JS dialogs across all views
    const xssFlag = await page.evaluate(() => (window as unknown as { __xss?: unknown }).__xss);
    expect(xssFlag).toBeUndefined();
    expect(dialogCount).toBe(0);
  });
});
