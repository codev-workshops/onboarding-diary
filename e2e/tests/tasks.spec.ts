import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";
import { LoginPage } from "../pages/login.page";
import { TasksPage, type TaskCategory, type TaskStatus } from "../pages/tasks.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

type TaskRecord = {
  id: number;
  title: string;
  status: TaskStatus;
  category: TaskCategory;
  dueDate: string | null;
  overdue: boolean;
};

async function apiLogin(request: APIRequestContext, account: AccountName): Promise<string> {
  const res = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email: ACCOUNTS[account].email, password: DEV_PASSWORD },
  });
  expect(res.status()).toBe(200);
  const body = (await res.json()) as { accessToken: string };
  return body.accessToken;
}

async function apiCreateTask(
  request: APIRequestContext,
  token: string,
  data: {
    recruitId?: number;
    title: string;
    description?: string | null;
    category: TaskCategory;
    dueDate?: string | null;
  },
): Promise<TaskRecord> {
  const res = await request.post(`${BACKEND_URL}/api/v1/tasks`, {
    headers: { Authorization: `Bearer ${token}` },
    data,
  });
  expect(res.status()).toBe(201);
  return (await res.json()) as TaskRecord;
}

async function apiUpdateTaskStatus(
  request: APIRequestContext,
  token: string,
  id: number,
  status: TaskStatus,
): Promise<TaskRecord> {
  const res = await request.patch(`${BACKEND_URL}/api/v1/tasks/${id}/status`, {
    headers: { Authorization: `Bearer ${token}` },
    data: { status },
  });
  expect(res.status()).toBe(200);
  return (await res.json()) as TaskRecord;
}

async function apiDeleteTask(request: APIRequestContext, token: string, id: number): Promise<void> {
  await request.delete(`${BACKEND_URL}/api/v1/tasks/${id}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
}

function uniqueTitle(prefix: string): string {
  return `${prefix} ${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
}

test.describe("Tasks management", { tag: "@regression" }, () => {
  test("TC-TASK-001 recruit creates task and transitions TODO -> IN_PROGRESS -> DONE -> reopen", async ({
    page,
    request,
  }) => {
    const token = await apiLogin(request, "recruit");
    const title = uniqueTitle("Lifecycle task");
    let createdId: number | null = null;

    try {
      await new LoginPage(page).loginAs("recruit");
      await expect(page).toHaveURL(/\/dashboard$/);

      const tasksPage = new TasksPage(page);
      await tasksPage.goto();

      createdId = await tasksPage.createTask({
        title,
        category: "TRAINING",
        dueDate: "2026-12-20",
        description: "Complete security training module",
      });

      await expect(tasksPage.feedback).toContainText("Task created.");
      await expect(tasksPage.row(createdId)).toBeVisible();
      await expect(tasksPage.titleCell(createdId)).toHaveText(title);
      await expect(tasksPage.categoryBadge(createdId)).toHaveText("Training");
      await expect(tasksPage.statusBadge(createdId)).toHaveText("To do");

      await tasksPage.transitionTask(createdId, "start");
      await expect(tasksPage.statusBadge(createdId)).toHaveText("In progress");
      await expect(tasksPage.feedback).toContainText(`Moved "${title}" to In progress.`);

      await tasksPage.transitionTask(createdId, "done");
      await expect(tasksPage.statusBadge(createdId)).toHaveText("Done");
      await expect(tasksPage.feedback).toContainText(`Moved "${title}" to Done.`);

      await tasksPage.transitionTask(createdId, "reopen");
      await expect(tasksPage.statusBadge(createdId)).toHaveText("In progress");
      await expect(tasksPage.feedback).toContainText(`Moved "${title}" to In progress.`);
    } finally {
      if (createdId !== null) {
        await apiDeleteTask(request, token, createdId);
      }
    }
  });

  test("TC-TASK-002 recruit edits and deletes their own task", async ({ page, request }) => {
    const token = await apiLogin(request, "recruit");
    const originalTitle = uniqueTitle("Editable task");
    const updatedTitle = uniqueTitle("Edited task");
    const created = await apiCreateTask(request, token, {
      title: originalTitle,
      description: "Initial notes",
      category: "DOCUMENTATION",
      dueDate: "2026-12-18",
    });

    try {
      await new LoginPage(page).loginAs("recruit");
      await expect(page).toHaveURL(/\/dashboard$/);

      const tasksPage = new TasksPage(page);
      await tasksPage.goto();

      await expect(tasksPage.row(created.id)).toBeVisible();
      await tasksPage.editTask(created.id, {
        title: updatedTitle,
        category: "PROJECT",
        dueDate: "2026-12-22",
        description: "Updated task details",
      });

      await expect(tasksPage.feedback).toContainText("Task updated.");
      await expect(tasksPage.titleCell(created.id)).toHaveText(updatedTitle);
      await expect(tasksPage.categoryBadge(created.id)).toHaveText("Project");
      await expect(tasksPage.dueDateCell(created.id)).toHaveText("2026-12-22");
      await expect(tasksPage.descriptionCell(created.id)).toHaveText("Updated task details");

      await tasksPage.deleteTask(created.id);
      await expect(tasksPage.feedback).toContainText("Task deleted.");
      await expect(tasksPage.row(created.id)).toHaveCount(0);
    } finally {
      await apiDeleteTask(request, token, created.id);
    }
  });

  test("TC-TASK-003 recruit filters by status, category, and overdue toggle with overdue badge", async ({
    page,
    request,
  }) => {
    const token = await apiLogin(request, "recruit");
    const createdIds: number[] = [];

    try {
      const overdueTask = await apiCreateTask(request, token, {
        title: uniqueTitle("Overdue access task"),
        category: "ACCESS_SETUP",
        dueDate: "2020-01-15",
      });
      createdIds.push(overdueTask.id);

      const inProgressTask = await apiCreateTask(request, token, {
        title: uniqueTitle("In progress training task"),
        category: "TRAINING",
        dueDate: "2099-06-15",
      });
      createdIds.push(inProgressTask.id);
      await apiUpdateTaskStatus(request, token, inProgressTask.id, "IN_PROGRESS");

      const donePastDueTask = await apiCreateTask(request, token, {
        title: uniqueTitle("Done past due meeting"),
        category: "MEETING",
        dueDate: "2020-01-20",
      });
      createdIds.push(donePastDueTask.id);
      await apiUpdateTaskStatus(request, token, donePastDueTask.id, "IN_PROGRESS");
      await apiUpdateTaskStatus(request, token, donePastDueTask.id, "DONE");

      await new LoginPage(page).loginAs("recruit");
      await expect(page).toHaveURL(/\/dashboard$/);

      const tasksPage = new TasksPage(page);
      await tasksPage.goto();

      // Past-due non-DONE task shows Overdue badge; future and DONE tasks do not.
      await expect(tasksPage.row(overdueTask.id)).toBeVisible();
      await expect(tasksPage.overdueBadge(overdueTask.id)).toHaveText("Overdue");
      await expect(tasksPage.overdueBadge(donePastDueTask.id)).toHaveCount(0);

      // Filter by status: IN_PROGRESS
      await tasksPage.filterByStatus("IN_PROGRESS");
      await expect(tasksPage.row(inProgressTask.id)).toBeVisible();
      await expect(tasksPage.overdueBadge(inProgressTask.id)).toHaveCount(0);
      await expect(tasksPage.row(overdueTask.id)).toHaveCount(0);
      await expect(tasksPage.row(donePastDueTask.id)).toHaveCount(0);

      // Clear filters and filter by category: ACCESS_SETUP
      await tasksPage.clearFilters();
      await tasksPage.filterByCategory("ACCESS_SETUP");
      await expect(tasksPage.row(overdueTask.id)).toBeVisible();
      await expect(tasksPage.row(inProgressTask.id)).toHaveCount(0);
      await expect(tasksPage.row(donePastDueTask.id)).toHaveCount(0);

      // Clear filters and toggle Overdue only
      await tasksPage.clearFilters();
      await tasksPage.setOverdueOnly(true);
      await expect(tasksPage.row(overdueTask.id)).toBeVisible();
      await expect(tasksPage.overdueBadge(overdueTask.id)).toBeVisible();
      await expect(tasksPage.row(inProgressTask.id)).toHaveCount(0);
      await expect(tasksPage.row(donePastDueTask.id)).toHaveCount(0);
    } finally {
      for (const id of createdIds) {
        await apiDeleteTask(request, token, id);
      }
    }
  });

  test("TC-TASK-004 manager creates task for recruit, sees it in team list, and recruit cannot edit or delete it", async ({
    browser,
    request,
  }) => {
    const managerToken = await apiLogin(request, "manager");
    const recruitToken = await apiLogin(request, "recruit");
    const title = uniqueTitle("Manager assigned task");
    let createdId: number | null = null;

    const managerContext = await browser.newContext();
    const recruitContext = await browser.newContext();

    try {
      const managerPage = await managerContext.newPage();
      await new LoginPage(managerPage).loginAs("manager");
      await expect(managerPage).toHaveURL(/\/dashboard$/);

      const managerTasks = new TasksPage(managerPage);
      await managerTasks.goto();

      createdId = await managerTasks.createTask({
        recruitLabel: "Riley Recruit",
        title,
        category: "ORIENTATION",
        dueDate: "2026-12-19",
        description: "Meet with team lead",
      });

      await expect(managerTasks.feedback).toContainText("Task created.");
      await expect(managerTasks.row(createdId)).toBeVisible();
      await expect(managerTasks.recruitCell(createdId)).toHaveText("Riley Recruit");
      await expect(managerTasks.editButton(createdId)).toBeVisible();
      await expect(managerTasks.deleteButton(createdId)).toBeVisible();

      await managerTasks.filterByRecruit("Riley Recruit");
      await expect(managerTasks.row(createdId)).toBeVisible();

      const recruitPage = await recruitContext.newPage();
      await new LoginPage(recruitPage).loginAs("recruit");
      await expect(recruitPage).toHaveURL(/\/dashboard$/);

      const recruitTasks = new TasksPage(recruitPage);
      await recruitTasks.goto();

      await expect(recruitTasks.row(createdId)).toBeVisible();
      await expect(recruitTasks.titleCell(createdId)).toHaveText(title);
      await expect(recruitTasks.actionButton(createdId, "start")).toBeVisible();
      await expect(recruitTasks.editButton(createdId)).toHaveCount(0);
      await expect(recruitTasks.deleteButton(createdId)).toHaveCount(0);

      // Verify backend enforces the same rule against direct API calls.
      const putRes = await request.put(`${BACKEND_URL}/api/v1/tasks/${createdId}`, {
        headers: { Authorization: `Bearer ${recruitToken}` },
        data: { title: "Tampered", category: "ORIENTATION" },
      });
      expect(putRes.status()).toBe(403);

      const delRes = await request.delete(`${BACKEND_URL}/api/v1/tasks/${createdId}`, {
        headers: { Authorization: `Bearer ${recruitToken}` },
      });
      expect(delRes.status()).toBe(403);
    } finally {
      await managerContext.close();
      await recruitContext.close();
      if (createdId !== null) {
        await apiDeleteTask(request, managerToken, createdId);
      }
    }
  });

  test("TC-TASK-005 tasks page has no serious accessibility violations", async ({ page }) => {
    await new LoginPage(page).loginAs("recruit");
    await expect(page).toHaveURL(/\/dashboard$/);

    const tasksPage = new TasksPage(page);
    await tasksPage.goto();

    const results = await new AxeBuilder({ page }).analyze();
    const serious = results.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious).toEqual([]);
  });
});
