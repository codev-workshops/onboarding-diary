import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { randomUUID } from "node:crypto";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { LoginPage } from "../pages/login.page";
import { SearchPage } from "../pages/search.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

type AuthSession = {
  accessToken: string;
  user: { id: number; fullName: string; managerId: number | null };
};

type IdDto = { id: number };

async function loginApi(request: APIRequestContext, account: AccountName): Promise<AuthSession> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email: ACCOUNTS[account].email, password: DEV_PASSWORD },
  });
  expect(response.status()).toBe(200);
  return (await response.json()) as AuthSession;
}

async function createTaskApi(
  request: APIRequestContext,
  token: string,
  payload: { title: string; description: string; category: string },
): Promise<IdDto> {
  const response = await request.post(`${BACKEND_URL}/api/v1/tasks`, {
    headers: { Authorization: `Bearer ${token}` },
    data: payload,
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as IdDto;
}

async function deleteTaskApi(request: APIRequestContext, token: string, id: number): Promise<void> {
  await request.delete(`${BACKEND_URL}/api/v1/tasks/${id}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
}

async function createIssueApi(
  request: APIRequestContext,
  token: string,
  payload: { title: string; description: string; priority: "LOW" | "MEDIUM" | "HIGH" },
): Promise<IdDto> {
  const response = await request.post(`${BACKEND_URL}/api/v1/issues`, {
    headers: { Authorization: `Bearer ${token}` },
    data: payload,
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as IdDto;
}

async function deleteIssueApi(request: APIRequestContext, token: string, id: number): Promise<void> {
  await request.delete(`${BACKEND_URL}/api/v1/issues/${id}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
}

async function createNoteApi(
  request: APIRequestContext,
  token: string,
  payload: { entryDate: string; title: string; body: string; isPrivate: boolean },
): Promise<IdDto> {
  const response = await request.post(`${BACKEND_URL}/api/v1/notes`, {
    headers: { Authorization: `Bearer ${token}` },
    data: payload,
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as IdDto;
}

async function deleteNoteApi(request: APIRequestContext, token: string, id: number): Promise<void> {
  await request.delete(`${BACKEND_URL}/api/v1/notes/${id}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
}

async function createFeedbackApi(
  request: APIRequestContext,
  token: string,
  payload: { recipientId: number; body: string; rating?: number; anonymous?: boolean },
): Promise<IdDto> {
  const response = await request.post(`${BACKEND_URL}/api/v1/feedback`, {
    headers: { Authorization: `Bearer ${token}` },
    data: payload,
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as IdDto;
}

async function deleteFeedbackApi(request: APIRequestContext, adminToken: string, id: number): Promise<void> {
  await request.delete(`${BACKEND_URL}/api/v1/feedback/${id}`, {
    headers: { Authorization: `Bearer ${adminToken}` },
  });
}

test.describe("Global search", { tag: "@regression" }, () => {
  test("TC-SRCH-001 recruit searches from top bar, sees grouped highlighted results, and navigates to target entry", async ({
    page,
    request,
  }) => {
    const [recruitSession, adminSession] = await Promise.all([
      loginApi(request, "recruit"),
      loginApi(request, "admin"),
    ]);
    const token = recruitSession.accessToken;
    const keyword = `kestrel${randomUUID().replace(/-/g, "").slice(0, 8)}`;

    const task = await createTaskApi(request, token, {
      title: `Configure ${keyword} tunnel`,
      description: `Set up local development tunnel for ${keyword}.`,
      category: "ACCESS_SETUP",
    });
    const issue = await createIssueApi(request, token, {
      title: `Timeout on ${keyword} gateway`,
      description: `Investigating intermittent ${keyword} connection drops.`,
      priority: "HIGH",
    });
    const note = await createNoteApi(request, token, {
      entryDate: "2026-03-15",
      title: `Notes on ${keyword}`,
      body: `Documented ${keyword} troubleshooting steps.`,
      isPrivate: true,
    });

    try {
      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const searchPage = new SearchPage(page);
      await searchPage.searchInTopBar(keyword);

      await expect(searchPage.globalGroup("TASK")).toBeVisible();
      await expect(searchPage.globalGroup("ISSUE")).toBeVisible();
      await expect(searchPage.globalGroup("NOTE")).toBeVisible();
      await expect(searchPage.globalGroup("FEEDBACK")).toHaveCount(0);

      await expect(searchPage.globalHit("TASK", task.id)).toBeVisible();
      await expect(searchPage.globalHit("ISSUE", issue.id)).toBeVisible();
      await expect(searchPage.globalHit("NOTE", note.id)).toBeVisible();

      const highlights = searchPage.globalHighlights();
      await expect(highlights.first()).toBeVisible();
      await expect(highlights.first()).toHaveText(new RegExp(keyword, "i"));

      // Filter quick popover results via type chip
      await searchPage.globalChip("ISSUE").click();
      await expect(searchPage.globalGroup("ISSUE")).toBeVisible();
      await expect(searchPage.globalGroup("TASK")).toHaveCount(0);
      await expect(searchPage.globalGroup("NOTE")).toHaveCount(0);

      // Click result and verify navigation to target issue page
      await searchPage.globalHit("ISSUE", issue.id).click();
      await expect(page).toHaveURL(new RegExp(`/issues/${issue.id}$`));
      await expect(searchPage.globalPopover).toHaveCount(0);
      await expect(page.getByRole("heading", { name: new RegExp(keyword, "i") })).toBeVisible();
    } finally {
      await Promise.all([
        deleteTaskApi(request, adminSession.accessToken, task.id),
        deleteIssueApi(request, adminSession.accessToken, issue.id),
        deleteNoteApi(request, token, note.id),
      ]);
    }
  });

  test("TC-SRCH-002 recruit filters /search page by type checkboxes and date range", async ({ page, request }) => {
    const [recruitSession, adminSession] = await Promise.all([
      loginApi(request, "recruit"),
      loginApi(request, "admin"),
    ]);
    const token = recruitSession.accessToken;
    const keyword = `falcon${randomUUID().replace(/-/g, "").slice(0, 8)}`;

    const task = await createTaskApi(request, token, {
      title: `Complete ${keyword} checklist`,
      description: `Verify ${keyword} onboarding steps.`,
      category: "ORIENTATION",
    });
    const issue = await createIssueApi(request, token, {
      title: `Blocked by ${keyword} permission`,
      description: `Missing repository access for ${keyword}.`,
      priority: "MEDIUM",
    });
    const earlyNote = await createNoteApi(request, token, {
      entryDate: "2026-01-10",
      title: `January ${keyword} kickoff`,
      body: `Initial ${keyword} notes from week one.`,
      isPrivate: true,
    });
    const lateNote = await createNoteApi(request, token, {
      entryDate: "2026-03-20",
      title: `March ${keyword} wrap-up`,
      body: `Final ${keyword} summary from month three.`,
      isPrivate: false,
    });

    try {
      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const searchPage = new SearchPage(page);
      await searchPage.goto({ q: keyword });

      await expect(searchPage.totalCount).toContainText("4 results");
      await expect(searchPage.group("TASK")).toBeVisible();
      await expect(searchPage.group("ISSUE")).toBeVisible();
      await expect(searchPage.group("NOTE")).toBeVisible();
      await expect(searchPage.group("FEEDBACK")).toHaveCount(0);
      await expect(searchPage.hit("TASK", task.id)).toBeVisible();
      await expect(searchPage.hit("ISSUE", issue.id)).toBeVisible();
      await expect(searchPage.hit("NOTE", earlyNote.id)).toBeVisible();
      await expect(searchPage.hit("NOTE", lateNote.id)).toBeVisible();
      await expect(searchPage.highlights().first()).toHaveText(new RegExp(keyword, "i"));

      // Filter by NOTE type checkbox
      await searchPage.typeCheckbox("NOTE").check();
      await expect(page).toHaveURL(/types=NOTE/);
      await expect(searchPage.totalCount).toContainText("2 results");
      await expect(searchPage.group("NOTE")).toBeVisible();
      await expect(searchPage.group("TASK")).toHaveCount(0);
      await expect(searchPage.group("ISSUE")).toHaveCount(0);

      // Narrow by date range to March only -> only lateNote matches
      await searchPage.setDateRange("2026-03-01", "2026-03-31");
      await expect(searchPage.totalCount).toContainText("1 result");
      await expect(searchPage.hit("NOTE", lateNote.id)).toBeVisible();
      await expect(searchPage.hit("NOTE", earlyNote.id)).toHaveCount(0);

      // Narrow by date range to January only -> only earlyNote matches
      await searchPage.setDateRange("2026-01-01", "2026-01-31");
      await expect(searchPage.totalCount).toContainText("1 result");
      await expect(searchPage.hit("NOTE", earlyNote.id)).toBeVisible();
      await expect(searchPage.hit("NOTE", lateNote.id)).toHaveCount(0);

      // Invalid date range shows validation error
      await searchPage.setDateRange("2026-04-01", "2026-01-31");
      await expect(searchPage.dateError).toBeVisible();

      // Clear resets query, filters, and returns to prompt state
      await searchPage.clearButton.click();
      await expect(searchPage.queryInput).toHaveValue("");
      await expect(searchPage.fromInput).toHaveValue("");
      await expect(searchPage.toInput).toHaveValue("");
      await expect(searchPage.promptState).toBeVisible();
    } finally {
      await Promise.all([
        deleteTaskApi(request, adminSession.accessToken, task.id),
        deleteIssueApi(request, adminSession.accessToken, issue.id),
        deleteNoteApi(request, token, earlyNote.id),
        deleteNoteApi(request, token, lateNote.id),
      ]);
    }
  });

  test("TC-SRCH-003 manager search excludes recruit private notes and anonymous feedback while showing shared items", async ({
    page,
    request,
  }) => {
    const [recruitSession, managerSession, adminSession] = await Promise.all([
      loginApi(request, "recruit"),
      loginApi(request, "manager"),
      loginApi(request, "admin"),
    ]);
    const runId = randomUUID().replace(/-/g, "").slice(0, 8);
    const commonKeyword = `scope${runId}`;
    const privateNoteKeyword = `privnote${runId}`;
    const anonFeedbackKeyword = `anonfb${runId}`;

    const privateNote = await createNoteApi(request, recruitSession.accessToken, {
      entryDate: "2026-03-18",
      title: `Private reflection ${privateNoteKeyword}`,
      body: `Confidential entry with ${commonKeyword} and ${privateNoteKeyword}.`,
      isPrivate: true,
    });
    const sharedNote = await createNoteApi(request, recruitSession.accessToken, {
      entryDate: "2026-03-18",
      title: `Shared summary ${commonKeyword}`,
      body: `Visible progress update for manager ${commonKeyword}.`,
      isPrivate: false,
    });
    const anonFeedback = await createFeedbackApi(request, recruitSession.accessToken, {
      recipientId: managerSession.user.id,
      rating: 4,
      body: `Anonymous feedback with ${commonKeyword} and ${anonFeedbackKeyword}.`,
      anonymous: true,
    });
    const namedFeedback = await createFeedbackApi(request, recruitSession.accessToken, {
      recipientId: managerSession.user.id,
      rating: 5,
      body: `Direct named feedback for manager ${commonKeyword}.`,
      anonymous: false,
    });

    try {
      await new LoginPage(page).loginAs("manager");
      await new AppShell(page).expectSignedInAs("MANAGER");

      const searchPage = new SearchPage(page);

      // Manager searching recruit's private note keyword gets 0 matches
      await searchPage.goto({ q: privateNoteKeyword });
      await expect(searchPage.emptyState).toBeVisible();
      await expect(searchPage.hit("NOTE", privateNote.id)).toHaveCount(0);

      // Manager searching anonymous feedback keyword gets 0 matches
      await searchPage.goto({ q: anonFeedbackKeyword });
      await expect(searchPage.emptyState).toBeVisible();
      await expect(searchPage.hit("FEEDBACK", anonFeedback.id)).toHaveCount(0);

      // Manager searching common keyword sees ONLY shared note and non-anonymous feedback
      await searchPage.goto({ q: commonKeyword });
      await expect(searchPage.totalCount).toContainText("2 results");
      await expect(searchPage.hit("NOTE", sharedNote.id)).toBeVisible();
      await expect(searchPage.hit("FEEDBACK", namedFeedback.id)).toBeVisible();
      await expect(searchPage.hit("NOTE", privateNote.id)).toHaveCount(0);
      await expect(searchPage.hit("FEEDBACK", anonFeedback.id)).toHaveCount(0);
    } finally {
      await Promise.all([
        deleteNoteApi(request, recruitSession.accessToken, privateNote.id),
        deleteNoteApi(request, recruitSession.accessToken, sharedNote.id),
        deleteFeedbackApi(request, adminSession.accessToken, anonFeedback.id),
        deleteFeedbackApi(request, adminSession.accessToken, namedFeedback.id),
      ]);
    }
  });

  test("TC-SRCH-004 search page has no serious accessibility violations", async ({ page, request }) => {
    const recruitSession = await loginApi(request, "recruit");
    const keyword = `a11y${randomUUID().replace(/-/g, "").slice(0, 8)}`;

    const note = await createNoteApi(request, recruitSession.accessToken, {
      entryDate: "2026-03-19",
      title: `Accessibility check ${keyword}`,
      body: `Verifying ${keyword} search page accessibility.`,
      isPrivate: true,
    });

    try {
      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const searchPage = new SearchPage(page);

      // Prompt state
      await searchPage.goto();
      await expect(searchPage.promptState).toBeVisible();
      const promptResults = await new AxeBuilder({ page }).analyze();
      const promptSerious = promptResults.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
      expect(promptSerious).toEqual([]);

      // Rendered results state with highlights
      await searchPage.goto({ q: keyword });
      await expect(searchPage.hit("NOTE", note.id)).toBeVisible();
      const resultPageAudit = await new AxeBuilder({ page }).analyze();
      const resultSerious = resultPageAudit.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
      expect(resultSerious).toEqual([]);
    } finally {
      await deleteNoteApi(request, recruitSession.accessToken, note.id);
    }
  });
});
