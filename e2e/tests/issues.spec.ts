import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { IssuesPage, type IssuePriority, type IssueStatus } from "../pages/issues.page";
import { LoginPage } from "../pages/login.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

type ApiIssue = {
  id: number;
  title: string;
  description: string;
  priority: IssuePriority;
  status: IssueStatus;
};

type ApiComment = {
  id: number;
  issueId: number;
  authorId: number;
  authorName: string;
  body: string;
};

async function loginViaApi(request: APIRequestContext, account: AccountName): Promise<string> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email: ACCOUNTS[account].email, password: DEV_PASSWORD },
  });
  expect(response.status()).toBe(200);
  const body = (await response.json()) as { accessToken: string };
  return body.accessToken;
}

async function createIssueViaApi(
  request: APIRequestContext,
  token: string,
  payload: { title: string; description: string; priority: IssuePriority; taskId?: number | null },
): Promise<ApiIssue> {
  const response = await request.post(`${BACKEND_URL}/api/v1/issues`, {
    headers: { Authorization: `Bearer ${token}` },
    data: payload,
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as ApiIssue;
}

async function transitionIssueViaApi(
  request: APIRequestContext,
  token: string,
  issueId: number,
  status: IssueStatus,
): Promise<ApiIssue> {
  const response = await request.patch(`${BACKEND_URL}/api/v1/issues/${issueId}/status`, {
    headers: { Authorization: `Bearer ${token}` },
    data: { status },
  });
  expect(response.status()).toBe(200);
  return (await response.json()) as ApiIssue;
}

async function addCommentViaApi(
  request: APIRequestContext,
  token: string,
  issueId: number,
  body: string,
): Promise<ApiComment> {
  const response = await request.post(`${BACKEND_URL}/api/v1/issues/${issueId}/comments`, {
    headers: { Authorization: `Bearer ${token}` },
    data: { body },
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as ApiComment;
}

async function deleteIssueViaApi(request: APIRequestContext, adminToken: string, issueId: number): Promise<void> {
  await request.delete(`${BACKEND_URL}/api/v1/issues/${issueId}`, {
    headers: { Authorization: `Bearer ${adminToken}` },
  });
}

function uniqueTag(prefix: string): string {
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
}

test.describe("Issues management", { tag: "@regression" }, () => {
  test("TC-ISS-001 recruit raises an issue and edits it while OPEN", async ({ page, request }) => {
    const adminToken = await loginViaApi(request, "admin");
    const tag = uniqueTag("iss001");
    const initialTitle = `VPN setup blocker ${tag}`;
    const updatedTitle = `VPN setup blocker updated ${tag}`;
    const updatedDescription = `Updated details for ${tag}: corporate certificate rejected.`;
    let createdId: number | null = null;

    try {
      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const issues = new IssuesPage(page);
      await issues.goto();

      createdId = await issues.raiseIssue({
        title: initialTitle,
        description: `Initial blocker description for ${tag}.`,
        priority: "HIGH",
      });

      await expect(issues.row(createdId)).toBeVisible();
      await expect(issues.rowPriority(createdId)).toHaveText("High");
      await expect(issues.rowStatus(createdId)).toHaveText("Open");

      await issues.openIssue(createdId);
      await expect(page.getByRole("heading", { name: initialTitle })).toBeVisible();
      await expect(issues.detailStatus).toHaveText("Open");
      await expect(issues.detailPriority).toHaveText("High");
      await expect(issues.editButton).toBeVisible();
      await expect(issues.deleteButton).toHaveCount(0);
      await expect(issues.statusActions).toHaveCount(0);

      await issues.editCurrentIssue({
        title: updatedTitle,
        description: updatedDescription,
        priority: "MEDIUM",
      });

      await expect(page.getByRole("heading", { name: updatedTitle })).toBeVisible();
      await expect(issues.detailDescription).toHaveText(updatedDescription);
      await expect(issues.detailPriority).toHaveText("Medium");
      await expect(issues.detailStatus).toHaveText("Open");
    } finally {
      if (createdId !== null) {
        await deleteIssueViaApi(request, adminToken, createdId);
      }
    }
  });

  test("TC-ISS-002 manager opens issue detail, adds a comment, and moves issue from IN_PROGRESS to RESOLVED", async ({
    page,
    request,
  }) => {
    const [recruitToken, adminToken] = await Promise.all([
      loginViaApi(request, "recruit"),
      loginViaApi(request, "admin"),
    ]);
    const tag = uniqueTag("iss002");
    const issue = await createIssueViaApi(request, recruitToken, {
      title: `GitHub repo access ${tag}`,
      description: `Need write access to onboarding repo (${tag}).`,
      priority: "HIGH",
    });

    try {
      await new LoginPage(page).loginAs("manager");
      await new AppShell(page).expectSignedInAs("MANAGER");

      const issues = new IssuesPage(page);
      await issues.goto();
      await expect(issues.raiseButton).toHaveCount(0);
      await expect(issues.row(issue.id)).toBeVisible();

      await issues.openIssue(issue.id);
      await expect(issues.editButton).toHaveCount(0);
      await expect(issues.deleteButton).toHaveCount(0);
      await expect(issues.detailStatus).toHaveText("Open");

      const managerComment = `Escalated to IT Ops for ${tag}.`;
      await issues.addComment(managerComment);
      await expect(issues.commentsList).toBeVisible();
      await expect(issues.commentsList).toContainText(managerComment);

      await issues.transitionStatus("start");
      await expect(issues.detailStatus).toHaveText("In progress");

      await issues.transitionStatus("resolve");
      await expect(issues.detailStatus).toHaveText("Resolved");
      await expect(issues.detailResolvedAt).toBeVisible();
    } finally {
      await deleteIssueViaApi(request, adminToken, issue.id);
    }
  });

  test("TC-ISS-003 recruit sees manager's comment, replies, and closes the resolved issue", async ({
    page,
    request,
  }) => {
    const [recruitToken, managerToken, adminToken] = await Promise.all([
      loginViaApi(request, "recruit"),
      loginViaApi(request, "manager"),
      loginViaApi(request, "admin"),
    ]);
    const tag = uniqueTag("iss003");
    const issue = await createIssueViaApi(request, recruitToken, {
      title: `Local DB seed error ${tag}`,
      description: `Seed script fails on H2 (${tag}).`,
      priority: "MEDIUM",
    });
    const managerCommentText = `Fixed in bootstrap script (${tag}), please verify.`;
    const managerComment = await addCommentViaApi(request, managerToken, issue.id, managerCommentText);
    await transitionIssueViaApi(request, managerToken, issue.id, "IN_PROGRESS");
    await transitionIssueViaApi(request, managerToken, issue.id, "RESOLVED");

    try {
      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const issues = new IssuesPage(page);
      await issues.goto();
      await issues.openIssue(issue.id);

      await expect(issues.detailStatus).toHaveText("Resolved");
      await expect(issues.editButton).toHaveCount(0);
      await expect(issues.commentBody(managerComment.id)).toHaveText(managerCommentText);

      const recruitReply = `Confirmed working locally (${tag}), closing now.`;
      await issues.addComment(recruitReply);

      const items = issues.commentsList.getByRole("listitem");
      await expect(items).toHaveCount(2);
      await expect(items.nth(0)).toContainText(managerCommentText);
      await expect(items.nth(1)).toContainText(recruitReply);

      await issues.transitionStatus("close");
      await expect(issues.detailStatus).toHaveText("Closed");
      await expect(issues.statusActions).toHaveCount(0);
    } finally {
      await deleteIssueViaApi(request, adminToken, issue.id);
    }
  });

  test("TC-ISS-004 filter issues by status and priority and admin deletes an issue", async ({ page, request }) => {
    const [recruitToken, managerToken, adminToken] = await Promise.all([
      loginViaApi(request, "recruit"),
      loginViaApi(request, "manager"),
      loginViaApi(request, "admin"),
    ]);
    const tag = uniqueTag("iss004");
    const openHighIssue = await createIssueViaApi(request, recruitToken, {
      title: `Open high priority ${tag}`,
      description: `High priority open blocker (${tag}).`,
      priority: "HIGH",
    });
    const inProgressLowIssue = await createIssueViaApi(request, recruitToken, {
      title: `In progress low priority ${tag}`,
      description: `Low priority in-progress blocker (${tag}).`,
      priority: "LOW",
    });
    await transitionIssueViaApi(request, managerToken, inProgressLowIssue.id, "IN_PROGRESS");

    let openHighDeleted = false;
    try {
      await new LoginPage(page).loginAs("admin");
      await new AppShell(page).expectSignedInAs("ADMIN");

      const issues = new IssuesPage(page);
      await issues.goto();
      await expect(issues.row(openHighIssue.id)).toBeVisible();
      await expect(issues.row(inProgressLowIssue.id)).toBeVisible();

      await issues.filterByStatus("IN_PROGRESS");
      await expect(issues.row(inProgressLowIssue.id)).toBeVisible();
      await expect(issues.row(openHighIssue.id)).toHaveCount(0);

      await issues.filterByPriority("LOW");
      await expect(issues.row(inProgressLowIssue.id)).toBeVisible();

      await issues.filterByPriority("HIGH");
      await expect(issues.row(inProgressLowIssue.id)).toHaveCount(0);

      await issues.clearFilters();
      await expect(issues.row(openHighIssue.id)).toBeVisible();
      await expect(issues.row(inProgressLowIssue.id)).toBeVisible();

      await issues.openIssue(openHighIssue.id);
      await issues.deleteCurrentIssue();
      openHighDeleted = true;

      await expect(issues.row(openHighIssue.id)).toHaveCount(0);
      await expect(issues.row(inProgressLowIssue.id)).toBeVisible();
    } finally {
      if (!openHighDeleted) {
        await deleteIssueViaApi(request, adminToken, openHighIssue.id);
      }
      await deleteIssueViaApi(request, adminToken, inProgressLowIssue.id);
    }
  });

  test("TC-ISS-005 issues list and detail pages have no serious accessibility violations", async ({
    page,
    request,
  }) => {
    const [recruitToken, adminToken] = await Promise.all([
      loginViaApi(request, "recruit"),
      loginViaApi(request, "admin"),
    ]);
    const tag = uniqueTag("iss005");
    const issue = await createIssueViaApi(request, recruitToken, {
      title: `A11y check issue ${tag}`,
      description: `Accessibility check description (${tag}).`,
      priority: "MEDIUM",
    });

    try {
      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const issues = new IssuesPage(page);
      await issues.goto();
      await expect(issues.row(issue.id)).toBeVisible();

      const listResults = await new AxeBuilder({ page }).analyze();
      const listSerious = listResults.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
      expect(listSerious).toEqual([]);

      await issues.openIssue(issue.id);
      await expect(issues.commentsSection).toBeVisible();

      const detailResults = await new AxeBuilder({ page }).analyze();
      const detailSerious = detailResults.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
      expect(detailSerious).toEqual([]);
    } finally {
      await deleteIssueViaApi(request, adminToken, issue.id);
    }
  });
});
