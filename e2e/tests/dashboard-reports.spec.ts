import { readFile } from "node:fs/promises";
import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { DashboardPage } from "../pages/dashboard.page";
import { LoginPage } from "../pages/login.page";
import { ReportsPage } from "../pages/reports.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

type AuthSession = {
  accessToken: string;
  user: { id: number; email: string; fullName: string; role: string };
};

type BackendSummary = {
  role: string;
  tasksByStatus: { todo: number; inProgress: number; blocked: number; done: number; total: number };
  overdueTasks: number;
  openIssues: number;
  feedbackCount: number;
  notesCount: number;
  activeRecruits: number | null;
  activeManagers: number | null;
};

type BackendRecruitProgress = {
  recruitId: number;
  fullName: string;
  email: string;
  tasksDone: number;
  tasksTotal: number;
  completionPercent: number;
  overdueTasks: number;
  openIssues: number;
};

async function apiLogin(request: APIRequestContext, account: AccountName): Promise<AuthSession> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email: ACCOUNTS[account].email, password: DEV_PASSWORD },
  });
  expect(response.status()).toBe(200);
  return (await response.json()) as AuthSession;
}

function authHeaders(token: string) {
  return { Authorization: `Bearer ${token}` };
}

function todayIsoDate(): string {
  return new Date().toISOString().slice(0, 10);
}

test.describe("Dashboard and reports", { tag: "@regression" }, () => {
  test.describe.configure({ mode: "serial" });

  test("TC-DASH-001 recruit dashboard shows real counts after creating tasks and an issue via API", async ({
    page,
    request,
  }) => {
    const recruit = await apiLogin(request, "recruit");

    const beforeRes = await request.get(`${BACKEND_URL}/api/v1/dashboard/summary`, {
      headers: authHeaders(recruit.accessToken),
    });
    expect(beforeRes.status()).toBe(200);
    const before = (await beforeRes.json()) as BackendSummary;

    const suffix = Date.now();
    const inProgressTaskRes = await request.post(`${BACKEND_URL}/api/v1/tasks`, {
      headers: authHeaders(recruit.accessToken),
      data: {
        title: `Dashboard in-progress task ${suffix}`,
        description: "Verify in-progress count on recruit dashboard",
        category: "ORIENTATION",
        dueDate: "2099-06-01",
      },
    });
    expect(inProgressTaskRes.status()).toBe(201);
    const inProgressTask = (await inProgressTaskRes.json()) as { id: number };

    const moveInProgressRes = await request.patch(`${BACKEND_URL}/api/v1/tasks/${inProgressTask.id}/status`, {
      headers: authHeaders(recruit.accessToken),
      data: { status: "IN_PROGRESS" },
    });
    expect(moveInProgressRes.status()).toBe(200);

    const doneTaskRes = await request.post(`${BACKEND_URL}/api/v1/tasks`, {
      headers: authHeaders(recruit.accessToken),
      data: {
        title: `Dashboard completed task ${suffix}`,
        description: "Verify completed count on recruit dashboard",
        category: "TRAINING",
        dueDate: "2099-06-01",
      },
    });
    expect(doneTaskRes.status()).toBe(201);
    const doneTask = (await doneTaskRes.json()) as { id: number };

    expect(
      (
        await request.patch(`${BACKEND_URL}/api/v1/tasks/${doneTask.id}/status`, {
          headers: authHeaders(recruit.accessToken),
          data: { status: "IN_PROGRESS" },
        })
      ).status(),
    ).toBe(200);
    expect(
      (
        await request.patch(`${BACKEND_URL}/api/v1/tasks/${doneTask.id}/status`, {
          headers: authHeaders(recruit.accessToken),
          data: { status: "DONE" },
        })
      ).status(),
    ).toBe(200);

    const issueRes = await request.post(`${BACKEND_URL}/api/v1/issues`, {
      headers: authHeaders(recruit.accessToken),
      data: {
        title: `Dashboard blocker issue ${suffix}`,
        description: "Verify open issues count on recruit dashboard",
        priority: "HIGH",
      },
    });
    expect(issueRes.status()).toBe(201);

    const shell = new AppShell(page);
    const dashboard = new DashboardPage(page);
    await new LoginPage(page).loginAs("recruit");
    await shell.expectSignedInAs("RECRUIT");
    await dashboard.expectSummaryLoaded();

    await expect(dashboard.statValue("tasks-done")).toHaveText(String(before.tasksByStatus.done + 1));
    await expect(dashboard.statValue("tasks-in-progress")).toHaveText(String(before.tasksByStatus.inProgress + 1));
    await expect(dashboard.statValue("open-issues")).toHaveText(String(before.openIssues + 1));
    await expect(dashboard.statValue("tasks-overdue")).toHaveText(String(before.overdueTasks));
    await expect(dashboard.statValue("feedback")).toHaveText(String(before.feedbackCount));
    await expect(dashboard.statValue("notes")).toHaveText(String(before.notesCount));

    await expect(dashboard.recruitsSection).toHaveCount(0);
    await expect(dashboard.viewReportsLink).toHaveCount(0);

    const axeResults = await new AxeBuilder({ page }).analyze();
    const serious = axeResults.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious).toEqual([]);
  });

  test("TC-DASH-002 manager dashboard shows team counts and per-recruit progress table", async ({ page, request }) => {
    const manager = await apiLogin(request, "manager");

    const [summaryRes, recruitsRes] = await Promise.all([
      request.get(`${BACKEND_URL}/api/v1/dashboard/summary`, { headers: authHeaders(manager.accessToken) }),
      request.get(`${BACKEND_URL}/api/v1/dashboard/recruits`, { headers: authHeaders(manager.accessToken) }),
    ]);
    expect(summaryRes.status()).toBe(200);
    expect(recruitsRes.status()).toBe(200);

    const summary = (await summaryRes.json()) as BackendSummary;
    const recruitsBody = (await recruitsRes.json()) as { items: BackendRecruitProgress[] };
    const seededRecruit = recruitsBody.items.find((r) => r.email === ACCOUNTS.recruit.email);
    expect(seededRecruit).toBeDefined();

    const shell = new AppShell(page);
    const dashboard = new DashboardPage(page);
    await new LoginPage(page).loginAs("manager");
    await shell.expectSignedInAs("MANAGER");
    await dashboard.expectSummaryLoaded();

    await expect(dashboard.statValue("recruits")).toHaveText(String(summary.activeRecruits ?? 0));
    await expect(dashboard.statValue("tasks-done")).toHaveText(String(summary.tasksByStatus.done));
    await expect(dashboard.statValue("tasks-overdue")).toHaveText(String(summary.overdueTasks));
    await expect(dashboard.statValue("open-issues")).toHaveText(String(summary.openIssues));
    await expect(dashboard.viewReportsLink).toBeVisible();

    await expect(dashboard.recruitsTable).toBeVisible();
    const recruitRow = dashboard.recruitRow(seededRecruit!.recruitId);
    await expect(recruitRow).toBeVisible();
    await expect(recruitRow).toContainText(seededRecruit!.fullName);
    await expect(dashboard.recruitTasks(seededRecruit!.recruitId)).toHaveText(
      `${seededRecruit!.tasksDone} / ${seededRecruit!.tasksTotal}`,
    );
    await expect(dashboard.recruitCompletion(seededRecruit!.recruitId)).toHaveText(
      `${seededRecruit!.completionPercent}%`,
    );
    await expect(dashboard.recruitOverdue(seededRecruit!.recruitId)).toHaveText(String(seededRecruit!.overdueTasks));
    await expect(dashboard.recruitIssues(seededRecruit!.recruitId)).toHaveText(String(seededRecruit!.openIssues));
  });

  test("TC-RPT-001 manager switches across all 4 report tabs, applies date filters, and downloads CSV", async ({
    page,
    request,
  }) => {
    const [manager, recruit] = await Promise.all([apiLogin(request, "manager"), apiLogin(request, "recruit")]);
    const suffix = Date.now();

    const [taskRes, issueRes, feedbackRes] = await Promise.all([
      request.post(`${BACKEND_URL}/api/v1/tasks`, {
        headers: authHeaders(recruit.accessToken),
        data: {
          title: `Report task ${suffix}`,
          description: "Seed data for tasks report tab",
          category: "ORIENTATION",
          dueDate: "2099-06-01",
        },
      }),
      request.post(`${BACKEND_URL}/api/v1/issues`, {
        headers: authHeaders(recruit.accessToken),
        data: {
          title: `Report issue ${suffix}`,
          description: "Seed data for issue aging tab",
          priority: "MEDIUM",
        },
      }),
      request.post(`${BACKEND_URL}/api/v1/feedback`, {
        headers: authHeaders(manager.accessToken),
        data: {
          recipientId: recruit.user.id,
          body: `Great onboarding progress ${suffix}`,
          rating: 5,
        },
      }),
    ]);
    expect(taskRes.status()).toBe(201);
    expect(issueRes.status()).toBe(201);
    expect(feedbackRes.status()).toBe(201);

    const shell = new AppShell(page);
    const dashboard = new DashboardPage(page);
    const reports = new ReportsPage(page);

    await new LoginPage(page).loginAs("manager");
    await shell.expectSignedInAs("MANAGER");
    await dashboard.viewReportsLink.click();
    await expect(page).toHaveURL(/\/reports$/);
    await expect(reports.root).toBeVisible();

    await expect(reports.table("recruit-progress")).toBeVisible();
    await expect(page.getByTestId(`report-recruit-row-${recruit.user.id}`)).toBeVisible();

    await reports.selectTab("tasks");
    await expect(page).toHaveURL(/tab=tasks/);
    await expect(reports.table("tasks")).toBeVisible();
    await expect(page.getByTestId("report-task-row-ORIENTATION")).toBeVisible();

    await reports.selectTab("issues");
    await expect(page).toHaveURL(/tab=issues/);
    await expect(reports.table("issues")).toBeVisible();
    await expect(page.getByTestId("report-issue-row-0-2d")).toBeVisible();

    await reports.selectTab("feedback");
    await expect(page).toHaveURL(/tab=feedback/);
    await expect(reports.table("feedback")).toBeVisible();
    await expect(page.getByTestId(`report-feedback-row-${recruit.user.id}`)).toBeVisible();

    await reports.selectTab("tasks");
    await expect(reports.table("tasks")).toBeVisible();

    await reports.setDateRange("2099-01-01", "2099-12-31");
    await expect(reports.emptyState).toBeVisible();

    await reports.emptyResetButton.click();
    await expect(reports.table("tasks")).toBeVisible();

    const today = todayIsoDate();
    await reports.setDateRange(today, today);
    await expect(reports.table("tasks")).toBeVisible();

    const download = await reports.exportCsv();
    expect(download.suggestedFilename()).toBe("tasks-report.csv");
    await expect(reports.exportStatus).toContainText("Exported tasks-report.csv");

    const downloadPath = await download.path();
    expect(downloadPath).not.toBeNull();
    const csvContent = await readFile(downloadPath!, "utf-8");
    const lines = csvContent.trim().split(/\r?\n/);
    expect(lines[0]).toBe("category,status,count");
    expect(lines.length).toBeGreaterThanOrEqual(2);

    const axeResults = await new AxeBuilder({ page }).analyze();
    const serious = axeResults.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious).toEqual([]);
  });

  test("TC-RPT-002 admin accesses reports and downloads recruit-progress CSV", async ({ page, request }) => {
    const recruit = await apiLogin(request, "recruit");

    const shell = new AppShell(page);
    const reports = new ReportsPage(page);

    await new LoginPage(page).loginAs("admin");
    await shell.expectSignedInAs("ADMIN");
    await reports.goto();
    await expect(reports.root).toBeVisible();
    await expect(reports.table("recruit-progress")).toBeVisible();
    await expect(page.getByTestId(`report-recruit-row-${recruit.user.id}`)).toBeVisible();

    const download = await reports.exportCsv();
    expect(download.suggestedFilename()).toBe("recruit-progress.csv");
    await expect(reports.exportStatus).toContainText("Exported recruit-progress.csv");

    const downloadPath = await download.path();
    expect(downloadPath).not.toBeNull();
    const csvContent = await readFile(downloadPath!, "utf-8");
    const lines = csvContent.trim().split(/\r?\n/);
    expect(lines[0]).toBe(
      "recruitId,fullName,email,managerName,startDate,active,tasksDone,tasksTotal,completionPercent,overdueTasks,openIssues",
    );
    expect(lines.length).toBeGreaterThanOrEqual(2);
    expect(csvContent).toContain(ACCOUNTS.recruit.email);
  });

  test("TC-RPT-003 recruit cannot access reports page or reports API", async ({ page, request }) => {
    const recruit = await apiLogin(request, "recruit");
    const apiRes = await request.get(`${BACKEND_URL}/api/v1/reports/recruit-progress`, {
      headers: authHeaders(recruit.accessToken),
    });
    expect(apiRes.status()).toBe(403);

    const shell = new AppShell(page);
    const reports = new ReportsPage(page);
    await new LoginPage(page).loginAs("recruit");
    await shell.expectSignedInAs("RECRUIT");

    await reports.goto();
    await expect(reports.accessDenied).toBeVisible();
    await expect(reports.root).toHaveCount(0);
  });
});
