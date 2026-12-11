import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { randomUUID } from "node:crypto";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { FeedbackPage } from "../pages/feedback.page";
import { LoginPage } from "../pages/login.page";
import { ReportsPage } from "../pages/reports.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

type AuthSession = {
  accessToken: string;
  user: { id: number; email: string; fullName: string; role: string; managerId: number | null };
};

type CreatedUser = {
  id: number;
  email: string;
  fullName: string;
  role: "RECRUIT" | "MANAGER" | "ADMIN";
  managerId: number | null;
  active: boolean;
};

type FeedbackDto = {
  id: number;
  authorId: number | null;
  authorName: string;
  recipientId: number;
  recipientName: string;
  direction: "MANAGER_TO_RECRUIT" | "RECRUIT_TO_MANAGER";
  rating: number | null;
  body: string;
  anonymous: boolean;
  createdAt: string;
};

function uniqueSuffix(): string {
  return `${Date.now()}-${randomUUID().slice(0, 8)}`;
}

async function apiLoginByCredentials(
  request: APIRequestContext,
  email: string,
  password: string,
): Promise<AuthSession> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email, password },
  });
  expect(response.status()).toBe(200);
  return (await response.json()) as AuthSession;
}

async function apiLogin(request: APIRequestContext, account: AccountName): Promise<AuthSession> {
  return apiLoginByCredentials(request, ACCOUNTS[account].email, DEV_PASSWORD);
}

async function apiCreateUser(
  request: APIRequestContext,
  adminToken: string,
  payload: {
    email: string;
    fullName: string;
    role: "RECRUIT" | "MANAGER" | "ADMIN";
    managerId?: number | null;
    temporaryPassword?: string;
  },
): Promise<CreatedUser> {
  const response = await request.post(`${BACKEND_URL}/api/v1/users`, {
    headers: { Authorization: `Bearer ${adminToken}` },
    data: {
      email: payload.email,
      fullName: payload.fullName,
      role: payload.role,
      managerId: payload.managerId ?? null,
      temporaryPassword: payload.temporaryPassword ?? DEV_PASSWORD,
    },
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as CreatedUser;
}

async function apiDeactivateUser(request: APIRequestContext, adminToken: string, userId: number) {
  const response = await request.put(`${BACKEND_URL}/api/v1/users/${userId}/status`, {
    headers: { Authorization: `Bearer ${adminToken}` },
    data: { active: false },
  });
  expect([200, 404]).toContain(response.status());
}

async function apiCreateFeedback(
  request: APIRequestContext,
  token: string,
  payload: { recipientId: number; body: string; rating?: number | null; anonymous?: boolean },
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

test.describe("Anonymous feedback workflows", { tag: "@regression" }, () => {
  test("TC-ANON-001 recruit submits anonymous feedback via modal and sees anonymous badge on their own entry", async ({
    page,
    request,
  }) => {
    const adminSession = await apiLogin(request, "admin");
    const uniqueBody = `Anonymous recruit feedback (${uniqueSuffix()})`;
    let createdId: number | null = null;

    try {
      await new LoginPage(page).loginAs("recruit");
      const shell = new AppShell(page);
      await shell.expectSignedInAs("RECRUIT");

      const feedbackPage = new FeedbackPage(page);
      await feedbackPage.goto();

      await expect(page.getByTestId("anonymous-feedback-summary")).toHaveCount(0);

      await feedbackPage.openGiveFeedbackModal();
      const anonymousCheckbox = page.getByTestId("feedback-anonymous-checkbox");
      await expect(anonymousCheckbox).toBeVisible();
      await expect(anonymousCheckbox).not.toBeChecked();

      await feedbackPage.ratingSelect.selectOption("4");
      await feedbackPage.bodyInput.fill(uniqueBody);
      await anonymousCheckbox.check();
      await expect(anonymousCheckbox).toBeChecked();

      const createResponsePromise = page.waitForResponse(
        (res) => res.url().includes("/api/v1/feedback") && res.request().method() === "POST",
      );
      await feedbackPage.submitButton.click();
      const createResponse = await createResponsePromise;
      expect(createResponse.status()).toBe(201);
      const created = (await createResponse.json()) as FeedbackDto;
      createdId = created.id;
      expect(created.anonymous).toBe(true);

      await expect(feedbackPage.giveModal).toBeHidden();
      await expect(feedbackPage.statusMessage).toHaveText("Feedback submitted.");

      const createdCard = feedbackPage.item(createdId);
      await expect(createdCard).toBeVisible();
      await expect(createdCard.getByTestId("feedback-anonymous-badge")).toBeVisible();
      await expect(createdCard.getByTestId("feedback-anonymous-badge")).toHaveText("Anonymous");
      await expect(feedbackPage.itemDirection(createdId)).toHaveText("Recruit → Manager");
      await expect(feedbackPage.itemRating(createdId)).toContainText("4/5");
      await expect(feedbackPage.itemAuthor(createdId)).toHaveText("Riley Recruit");
      await expect(feedbackPage.itemRecipient(createdId)).toHaveText("Morgan Manager");
      await expect(feedbackPage.itemBody(createdId)).toHaveText(uniqueBody);
    } finally {
      if (createdId !== null) {
        await apiDeleteFeedback(request, adminSession.accessToken, createdId);
      }
    }
  });

  test("TC-ANON-002 manager with fewer than 3 recruits sees suppressed privacy notices, no anonymous list entry, and no anonymous checkbox", async ({
    page,
    request,
  }) => {
    const adminSession = await apiLogin(request, "admin");
    const suffix = uniqueSuffix();

    const smallCohortManager = await apiCreateUser(request, adminSession.accessToken, {
      email: `anon-small-mgr-${suffix}@example.com`,
      fullName: `Small Cohort Manager ${suffix}`,
      role: "MANAGER",
    });
    const soleRecruit = await apiCreateUser(request, adminSession.accessToken, {
      email: `anon-small-rec-${suffix}@example.com`,
      fullName: `Small Cohort Recruit ${suffix}`,
      role: "RECRUIT",
      managerId: smallCohortManager.id,
    });

    const recruitSession = await apiLoginByCredentials(request, soleRecruit.email, DEV_PASSWORD);
    const uniqueBody = `Suppressed small-cohort feedback (${suffix})`;
    const seededAnonymous = await apiCreateFeedback(request, recruitSession.accessToken, {
      recipientId: smallCohortManager.id,
      rating: 5,
      body: uniqueBody,
      anonymous: true,
    });

    try {
      const loginPage = new LoginPage(page);
      await loginPage.goto();
      await loginPage.login(smallCohortManager.email, DEV_PASSWORD);
      const shell = new AppShell(page);
      await shell.expectSignedInAs("MANAGER");

      const feedbackPage = new FeedbackPage(page);
      await feedbackPage.goto();

      const summaryCard = page.getByTestId("anonymous-feedback-summary");
      await expect(summaryCard).toBeVisible();
      await expect(page.getByTestId("anonymous-summary-suppressed")).toBeVisible();
      await expect(page.getByTestId("anonymous-summary-suppressed")).toContainText("3 or more recruits");
      await expect(page.getByTestId("anonymous-comments-list")).toHaveCount(0);
      await expect(page.getByTestId("anonymous-comment-item")).toHaveCount(0);

      await expect(feedbackPage.item(seededAnonymous.id)).toHaveCount(0);
      await expect(feedbackPage.root).not.toContainText(uniqueBody);

      await feedbackPage.selectDirection("RECRUIT_TO_MANAGER");
      await expect(feedbackPage.item(seededAnonymous.id)).toHaveCount(0);
      await expect(feedbackPage.root).not.toContainText(uniqueBody);

      await feedbackPage.openGiveFeedbackModal();
      await expect(page.getByTestId("feedback-anonymous-checkbox")).toHaveCount(0);
      await feedbackPage.cancelButton.click();
      await expect(feedbackPage.giveModal).toBeHidden();

      const reportsPage = new ReportsPage(page);
      await reportsPage.goto("tab=feedback");
      await expect(reportsPage.root).toBeVisible();
      await expect(reportsPage.tab("feedback")).toHaveAttribute("aria-selected", "true");

      const reportSummary = page.getByTestId("report-anonymous-summary");
      await expect(reportSummary).toBeVisible();
      const reportSuppressed = page.getByTestId("report-anonymous-summary-suppressed");
      await expect(reportSuppressed).toBeVisible();
      await expect(reportSuppressed).toContainText("3 or more recruits");
      await expect(reportSummary.getByTestId("anonymous-comment-item")).toHaveCount(0);
      await expect(reportsPage.root).not.toContainText(uniqueBody);
    } finally {
      await apiDeleteFeedback(request, adminSession.accessToken, seededAnonymous.id);
      await apiDeactivateUser(request, adminSession.accessToken, soleRecruit.id);
      await apiDeactivateUser(request, adminSession.accessToken, smallCohortManager.id);
    }
  });

  test("TC-ANON-003 manager with 3 active recruits sees k-anonymous aggregate summary on /feedback and /reports with zero recruit identities", async ({
    page,
    request,
  }) => {
    const adminSession = await apiLogin(request, "admin");
    const suffix = uniqueSuffix();

    const createdUserIds: number[] = [];
    const createdFeedbackIds: number[] = [];

    try {
      const dedicatedManager = await apiCreateUser(request, adminSession.accessToken, {
        email: `anon-mgr-${suffix}@onboarding.local`,
        fullName: `Cohort Manager ${suffix}`,
        role: "MANAGER",
      });
      createdUserIds.push(dedicatedManager.id);

      const recruitSpecs = [
        {
          email: `anon-rec1-${suffix}@onboarding.local`,
          fullName: `Alpha Recruit ${suffix}`,
          rating: 5,
          body: `Helpful weekly onboarding check-ins (${suffix}-1)`,
        },
        {
          email: `anon-rec2-${suffix}@onboarding.local`,
          fullName: `Beta Recruit ${suffix}`,
          rating: 3,
          body: `Would appreciate more architecture walkthroughs (${suffix}-2)`,
        },
        {
          email: `anon-rec3-${suffix}@onboarding.local`,
          fullName: `Gamma Recruit ${suffix}`,
          rating: 4,
          body: `Clear setup docs for local development (${suffix}-3)`,
        },
      ];

      const createdRecruits: CreatedUser[] = [];
      for (const spec of recruitSpecs) {
        const recruit = await apiCreateUser(request, adminSession.accessToken, {
          email: spec.email,
          fullName: spec.fullName,
          role: "RECRUIT",
          managerId: dedicatedManager.id,
        });
        createdUserIds.push(recruit.id);
        createdRecruits.push(recruit);
      }

      for (let i = 0; i < recruitSpecs.length; i++) {
        const spec = recruitSpecs[i];
        const recruitSession = await apiLoginByCredentials(request, spec.email, DEV_PASSWORD);
        const feedback = await apiCreateFeedback(request, recruitSession.accessToken, {
          recipientId: dedicatedManager.id,
          rating: spec.rating,
          body: spec.body,
          anonymous: true,
        });
        createdFeedbackIds.push(feedback.id);
      }

      const loginPage = new LoginPage(page);
      await loginPage.goto();
      await loginPage.login(dedicatedManager.email, DEV_PASSWORD);
      const shell = new AppShell(page);
      await shell.expectSignedInAs("MANAGER");

      const feedbackPage = new FeedbackPage(page);
      await feedbackPage.goto();

      const summaryCard = page.getByTestId("anonymous-feedback-summary");
      await expect(summaryCard).toBeVisible();
      await expect(page.getByTestId("anonymous-summary-suppressed")).toHaveCount(0);
      await expect(page.getByTestId("anonymous-summary-cohort-size")).toHaveText("3");
      await expect(page.getByTestId("anonymous-summary-count")).toHaveText("3");
      await expect(page.getByTestId("anonymous-summary-rating")).toHaveText("4.0 / 5");

      const feedbackCommentItems = page.getByTestId("anonymous-comments-list").getByTestId("anonymous-comment-item");
      await expect(feedbackCommentItems).toHaveCount(3);
      const feedbackCommentTexts = await feedbackCommentItems.allTextContents();
      for (const spec of recruitSpecs) {
        expect(feedbackCommentTexts).toContain(spec.body);
      }

      const summaryText = (await summaryCard.textContent()) ?? "";
      for (const spec of recruitSpecs) {
        expect(summaryText).not.toContain(spec.fullName);
        expect(summaryText).not.toContain(spec.email);
      }

      await expect(feedbackPage.emptyState).toBeVisible();
      for (const id of createdFeedbackIds) {
        await expect(feedbackPage.item(id)).toHaveCount(0);
      }

      const reportsPage = new ReportsPage(page);
      await reportsPage.goto("tab=feedback");
      await expect(reportsPage.root).toBeVisible();
      await expect(reportsPage.tab("feedback")).toHaveAttribute("aria-selected", "true");

      const reportSummary = page.getByTestId("report-anonymous-summary");
      await expect(reportSummary).toBeVisible();
      await expect(page.getByTestId("report-anonymous-summary-suppressed")).toHaveCount(0);
      await expect(page.getByTestId("report-anonymous-cohort-size")).toHaveText("3");
      await expect(page.getByTestId("report-anonymous-count")).toHaveText("3");
      await expect(page.getByTestId("report-anonymous-rating")).toHaveText("4.0 / 5");

      const reportCommentItems = page.getByTestId("report-anonymous-comments").getByTestId("anonymous-comment-item");
      await expect(reportCommentItems).toHaveCount(3);
      const reportCommentTexts = await reportCommentItems.allTextContents();
      for (const spec of recruitSpecs) {
        expect(reportCommentTexts).toContain(spec.body);
      }

      const reportSummaryText = (await reportSummary.textContent()) ?? "";
      for (const spec of recruitSpecs) {
        expect(reportSummaryText).not.toContain(spec.fullName);
        expect(reportSummaryText).not.toContain(spec.email);
      }

      await reportsPage.selectRecruit(createdRecruits[0].id);
      await expect(page.getByTestId("report-anonymous-summary-suppressed")).toBeVisible();
      await expect(reportSummary.getByTestId("anonymous-comment-item")).toHaveCount(0);

      await reportsPage.resetFilters();
      await expect(page.getByTestId("report-anonymous-summary-suppressed")).toHaveCount(0);
      await expect(page.getByTestId("report-anonymous-count")).toHaveText("3");
    } finally {
      for (const feedbackId of createdFeedbackIds) {
        await apiDeleteFeedback(request, adminSession.accessToken, feedbackId);
      }
      for (const userId of createdUserIds) {
        await apiDeactivateUser(request, adminSession.accessToken, userId);
      }
    }
  });

  test("TC-ANON-004 anonymous summary sections on feedback and reports pages have no serious accessibility violations", async ({
    page,
  }) => {
    await new LoginPage(page).loginAs("manager");
    const shell = new AppShell(page);
    await shell.expectSignedInAs("MANAGER");

    const feedbackPage = new FeedbackPage(page);
    await feedbackPage.goto();
    await expect(page.getByTestId("anonymous-feedback-summary")).toBeVisible();

    const feedbackAxe = await new AxeBuilder({ page }).analyze();
    expect(feedbackAxe.violations.filter((v) => v.impact === "serious" || v.impact === "critical")).toEqual([]);

    const reportsPage = new ReportsPage(page);
    await reportsPage.goto("tab=feedback");
    await expect(page.getByTestId("report-anonymous-summary")).toBeVisible();

    const reportsAxe = await new AxeBuilder({ page }).analyze();
    expect(reportsAxe.violations.filter((v) => v.impact === "serious" || v.impact === "critical")).toEqual([]);
  });
});
