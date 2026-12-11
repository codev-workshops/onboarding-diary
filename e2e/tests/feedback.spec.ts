import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { FeedbackPage } from "../pages/feedback.page";
import { LoginPage } from "../pages/login.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

type AuthSession = {
  accessToken: string;
  user: { id: number; fullName: string; managerId: number | null };
};

type FeedbackDto = {
  id: number;
  authorId: number;
  authorName: string;
  recipientId: number;
  recipientName: string;
  direction: "MANAGER_TO_RECRUIT" | "RECRUIT_TO_MANAGER";
  rating: number | null;
  body: string;
  createdAt: string;
};

async function apiLogin(request: APIRequestContext, account: AccountName): Promise<AuthSession> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email: ACCOUNTS[account].email, password: DEV_PASSWORD },
  });
  expect(response.status()).toBe(200);
  return (await response.json()) as AuthSession;
}

async function apiCreateFeedback(
  request: APIRequestContext,
  token: string,
  payload: { recipientId: number; body: string; rating?: number | null },
): Promise<FeedbackDto> {
  const response = await request.post(`${BACKEND_URL}/api/v1/feedback`, {
    headers: { Authorization: `Bearer ${token}` },
    data: payload,
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as FeedbackDto;
}

async function apiDeleteFeedback(request: APIRequestContext, adminToken: string, id: number) {
  const response = await request.delete(`${BACKEND_URL}/api/v1/feedback/${id}`, {
    headers: { Authorization: `Bearer ${adminToken}` },
  });
  expect([204, 404]).toContain(response.status());
}

test.describe("Feedback workflows", { tag: "@regression" }, () => {
  test("TC-FB-001 manager gives rated feedback to their recruit", async ({ page, request }) => {
    const adminSession = await apiLogin(request, "admin");
    const uniqueBody = `Strong first-week onboarding progress (${Date.now()}-${Math.random().toString(36).slice(2, 8)})`;
    let createdId: number | null = null;

    try {
      await new LoginPage(page).loginAs("manager");
      const shell = new AppShell(page);
      await shell.expectSignedInAs("MANAGER");
      await shell.navLink("feedback").click();
      await expect(page).toHaveURL(/\/feedback$/);

      const feedbackPage = new FeedbackPage(page);
      await expect(feedbackPage.root).toBeVisible();

      createdId = await feedbackPage.submitFeedback({
        recipientLabel: "Riley Recruit",
        rating: 5,
        body: uniqueBody,
      });

      await expect(feedbackPage.item(createdId)).toBeVisible();
      await expect(feedbackPage.itemDirection(createdId)).toHaveText("Manager → Recruit");
      await expect(feedbackPage.itemRating(createdId)).toContainText("5/5");
      await expect(feedbackPage.itemAuthor(createdId)).toHaveText("Morgan Manager");
      await expect(feedbackPage.itemRecipient(createdId)).toHaveText("Riley Recruit");
      await expect(feedbackPage.itemBody(createdId)).toHaveText(uniqueBody);
      await expect(feedbackPage.itemDeleteButton(createdId)).toHaveCount(0);
    } finally {
      if (createdId !== null) {
        await apiDeleteFeedback(request, adminSession.accessToken, createdId);
      }
    }
  });

  test("TC-FB-002 recruit sees manager feedback, filters by direction, and submits feedback back to manager", async ({
    page,
    request,
  }) => {
    const [adminSession, managerSession, recruitSession] = await Promise.all([
      apiLogin(request, "admin"),
      apiLogin(request, "manager"),
      apiLogin(request, "recruit"),
    ]);

    const suffix = `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
    const managerBody = `Great job pairing on your first task (${suffix})`;
    const recruitBody = `Thank you for the clear onboarding checklist (${suffix})`;

    const managerFeedback = await apiCreateFeedback(request, managerSession.accessToken, {
      recipientId: recruitSession.user.id,
      rating: 4,
      body: managerBody,
    });

    let recruitFeedbackId: number | null = null;

    try {
      await new LoginPage(page).loginAs("recruit");
      const shell = new AppShell(page);
      await shell.expectSignedInAs("RECRUIT");

      const feedbackPage = new FeedbackPage(page);
      await feedbackPage.goto();

      await expect(feedbackPage.item(managerFeedback.id)).toBeVisible();
      await expect(feedbackPage.itemDirection(managerFeedback.id)).toHaveText("Manager → Recruit");
      await expect(feedbackPage.itemRating(managerFeedback.id)).toContainText("4/5");
      await expect(feedbackPage.itemAuthor(managerFeedback.id)).toHaveText("Morgan Manager");
      await expect(feedbackPage.itemRecipient(managerFeedback.id)).toHaveText("Riley Recruit");
      await expect(feedbackPage.itemBody(managerFeedback.id)).toHaveText(managerBody);
      await expect(feedbackPage.itemDeleteButton(managerFeedback.id)).toHaveCount(0);

      await feedbackPage.selectDirection("MANAGER_TO_RECRUIT");
      await expect(page).toHaveURL(/\/feedback\?direction=MANAGER_TO_RECRUIT$/);
      await expect(feedbackPage.item(managerFeedback.id)).toBeVisible();

      recruitFeedbackId = await feedbackPage.submitFeedback({
        rating: 5,
        body: recruitBody,
      });

      await feedbackPage.selectDirection("RECRUIT_TO_MANAGER");
      await expect(page).toHaveURL(/\/feedback\?direction=RECRUIT_TO_MANAGER$/);
      await expect(feedbackPage.item(managerFeedback.id)).toHaveCount(0);
      await expect(feedbackPage.item(recruitFeedbackId)).toBeVisible();
      await expect(feedbackPage.itemDirection(recruitFeedbackId)).toHaveText("Recruit → Manager");
      await expect(feedbackPage.itemRating(recruitFeedbackId)).toContainText("5/5");
      await expect(feedbackPage.itemAuthor(recruitFeedbackId)).toHaveText("Riley Recruit");
      await expect(feedbackPage.itemRecipient(recruitFeedbackId)).toHaveText("Morgan Manager");
      await expect(feedbackPage.itemBody(recruitFeedbackId)).toHaveText(recruitBody);

      await feedbackPage.selectDirection("ALL");
      await expect(page).toHaveURL(/\/feedback$/);
      await expect(feedbackPage.item(managerFeedback.id)).toBeVisible();
      await expect(feedbackPage.item(recruitFeedbackId)).toBeVisible();
    } finally {
      await apiDeleteFeedback(request, adminSession.accessToken, managerFeedback.id);
      if (recruitFeedbackId !== null) {
        await apiDeleteFeedback(request, adminSession.accessToken, recruitFeedbackId);
      }
    }
  });

  test("TC-FB-003 admin views feedback and deletes an entry via moderation delete", async ({ page, request }) => {
    const [adminSession, managerSession, recruitSession] = await Promise.all([
      apiLogin(request, "admin"),
      apiLogin(request, "manager"),
      apiLogin(request, "recruit"),
    ]);

    const uniqueBody = `Moderation target feedback (${Date.now()}-${Math.random().toString(36).slice(2, 8)})`;
    const seeded = await apiCreateFeedback(request, managerSession.accessToken, {
      recipientId: recruitSession.user.id,
      rating: 3,
      body: uniqueBody,
    });

    try {
      await new LoginPage(page).loginAs("admin");
      const shell = new AppShell(page);
      await shell.expectSignedInAs("ADMIN");

      const feedbackPage = new FeedbackPage(page);
      await feedbackPage.goto();

      await expect(feedbackPage.giveFeedbackButton).toHaveCount(0);
      await expect(feedbackPage.item(seeded.id)).toBeVisible();
      await expect(feedbackPage.itemBody(seeded.id)).toHaveText(uniqueBody);

      await feedbackPage.itemDeleteButton(seeded.id).click();
      await expect(feedbackPage.deleteModal).toBeVisible();
      await expect(feedbackPage.deleteMessage).toContainText("Morgan Manager");
      await expect(feedbackPage.deleteMessage).toContainText("Riley Recruit");
      await feedbackPage.deleteConfirmButton.click();
      await expect(feedbackPage.deleteModal).toBeHidden();
      await expect(feedbackPage.statusMessage).toHaveText("Feedback deleted.");

      await expect(feedbackPage.item(seeded.id)).toHaveCount(0);

      const verifyResponse = await request.get(`${BACKEND_URL}/api/v1/feedback/${seeded.id}`, {
        headers: { Authorization: `Bearer ${adminSession.accessToken}` },
      });
      expect(verifyResponse.status()).toBe(404);
    } finally {
      await apiDeleteFeedback(request, adminSession.accessToken, seeded.id);
    }
  });

  test("TC-FB-004 feedback page has no serious accessibility violations", async ({ page }) => {
    await new LoginPage(page).loginAs("recruit");
    const shell = new AppShell(page);
    await shell.expectSignedInAs("RECRUIT");

    const feedbackPage = new FeedbackPage(page);
    await feedbackPage.goto();

    const results = await new AxeBuilder({ page }).analyze();
    const serious = results.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious).toEqual([]);
  });
});
