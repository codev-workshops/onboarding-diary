import { randomUUID } from "node:crypto";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { ACCOUNTS, DEV_PASSWORD } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { LoginPage } from "../pages/login.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";
const XSS_PAYLOAD = "<script>alert(1)</script>";
const SQLI_PAYLOAD = "' OR 1=1 --";

interface AuthPayload {
  accessToken: string;
  refreshToken: string;
  user: { id: number; email: string; role: string };
}

function uniqueEmail(prefix = "sec"): string {
  return `${prefix}-${randomUUID()}@example.test`;
}

async function apiLogin(request: APIRequestContext, email: string, password = DEV_PASSWORD): Promise<AuthPayload> {
  const res = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email, password },
  });
  expect(res.status()).toBe(200);
  return (await res.json()) as AuthPayload;
}

async function apiSignup(
  request: APIRequestContext,
  email: string,
  password = DEV_PASSWORD,
  fullName = "Security Test Recruit",
): Promise<AuthPayload> {
  const res = await request.post(`${BACKEND_URL}/api/v1/auth/signup`, {
    data: { email, password, fullName },
  });
  expect(res.status()).toBe(201);
  return (await res.json()) as AuthPayload;
}

function bearer(token: string) {
  return { Authorization: `Bearer ${token}` };
}

test.describe("Security matrix & XSS/SQLi rendering", { tag: ["@security", "@smoke"] }, () => {
  test("TC-SEC-101 protected API endpoints reject unauthenticated requests with 401 problem+json", async ({
    request,
  }) => {
    const endpoints = [
      "/api/v1/auth/me",
      "/api/v1/users",
      "/api/v1/tasks",
      "/api/v1/issues",
      "/api/v1/feedback",
      "/api/v1/notes",
      "/api/v1/dashboard/summary",
      "/api/v1/dashboard/recruits",
      "/api/v1/reports/recruit-progress",
      "/api/v1/reports/tasks",
      "/api/v1/reports/issues",
      "/api/v1/reports/feedback",
    ];

    for (const path of endpoints) {
      const res = await request.get(`${BACKEND_URL}${path}`);
      expect(res.status(), `GET ${path} should be 401`).toBe(401);
      expect(res.headers()["content-type"]).toContain("application/problem+json");
    }
  });

  test("TC-SEC-102 recruit is forbidden from manager/admin endpoints with 403 problem+json", async ({ request }) => {
    const recruit = await apiLogin(request, ACCOUNTS.recruit.email);
    const forbiddenEndpoints = [
      "/api/v1/users",
      "/api/v1/dashboard/recruits",
      "/api/v1/reports/recruit-progress",
      "/api/v1/reports/tasks",
      "/api/v1/reports/issues",
      "/api/v1/reports/feedback",
    ];

    for (const path of forbiddenEndpoints) {
      const res = await request.get(`${BACKEND_URL}${path}`, { headers: bearer(recruit.accessToken) });
      expect(res.status(), `GET ${path} as RECRUIT should be 403`).toBe(403);
      expect(res.headers()["content-type"]).toContain("application/problem+json");
    }
  });

  test("TC-SEC-103 and TC-SEC-104 tampered JWT and deactivated user JWT are rejected with 401", async ({ request }) => {
    const admin = await apiLogin(request, ACCOUNTS.admin.email);
    const email = uniqueEmail("deact");
    const created = await apiSignup(request, email);

    // Tampered payload
    const [header, payload, sig] = created.accessToken.split(".");
    const tamperedPayload = Buffer.from(
      Buffer.from(payload, "base64url").toString("utf8").replace("RECRUIT", "ADMIN"),
      "utf8",
    ).toString("base64url");
    const tamperedRes = await request.get(`${BACKEND_URL}/api/v1/auth/me`, {
      headers: bearer(`${header}.${tamperedPayload}.${sig}`),
    });
    expect(tamperedRes.status()).toBe(401);
    expect(tamperedRes.headers()["content-type"]).toContain("application/problem+json");

    // Deactivate user via admin API
    const deactivateRes = await request.put(`${BACKEND_URL}/api/v1/users/${created.user.id}/status`, {
      headers: bearer(admin.accessToken),
      data: { active: false },
    });
    expect(deactivateRes.status()).toBe(200);

    // Previously active JWT is immediately rejected
    const afterDeactRes = await request.get(`${BACKEND_URL}/api/v1/auth/me`, {
      headers: bearer(created.accessToken),
    });
    expect(afterDeactRes.status()).toBe(401);
    expect(afterDeactRes.headers()["content-type"]).toContain("application/problem+json");
  });

  test("TC-SEC-105 and TC-SEC-107 cross-recruit IDOR and private note access return 404", async ({ request }) => {
    const admin = await apiLogin(request, ACCOUNTS.admin.email);
    const manager = await apiLogin(request, ACCOUNTS.manager.email);
    const recruitA = await apiSignup(request, uniqueEmail("recA"), DEV_PASSWORD, "Recruit A");
    const recruitB = await apiSignup(request, uniqueEmail("recB"), DEV_PASSWORD, "Recruit B");

    const taskRes = await request.post(`${BACKEND_URL}/api/v1/tasks`, {
      headers: bearer(recruitB.accessToken),
      data: { title: "Recruit B task", description: "Private", category: "ACCESS_SETUP" },
    });
    expect(taskRes.status()).toBe(201);
    const taskId = ((await taskRes.json()) as { id: number }).id;

    const noteRes = await request.post(`${BACKEND_URL}/api/v1/notes`, {
      headers: bearer(recruitB.accessToken),
      data: { title: "Recruit B private note", body: "Strictly private", isPrivate: true },
    });
    expect(noteRes.status()).toBe(201);
    const noteId = ((await noteRes.json()) as { id: number }).id;

    // Recruit A -> Recruit B task & note
    expect((await request.get(`${BACKEND_URL}/api/v1/tasks/${taskId}`, { headers: bearer(recruitA.accessToken) })).status()).toBe(404);
    expect((await request.delete(`${BACKEND_URL}/api/v1/tasks/${taskId}`, { headers: bearer(recruitA.accessToken) })).status()).toBe(404);
    expect((await request.get(`${BACKEND_URL}/api/v1/notes/${noteId}`, { headers: bearer(recruitA.accessToken) })).status()).toBe(404);

    // Manager & Admin -> Recruit B private note
    expect((await request.get(`${BACKEND_URL}/api/v1/notes/${noteId}`, { headers: bearer(manager.accessToken) })).status()).toBe(404);
    expect((await request.get(`${BACKEND_URL}/api/v1/notes/${noteId}`, { headers: bearer(admin.accessToken) })).status()).toBe(404);

    // Private note never appears in manager or admin lists
    for (const token of [manager.accessToken, admin.accessToken]) {
      const listRes = await request.get(`${BACKEND_URL}/api/v1/notes?size=100`, { headers: bearer(token) });
      expect(listRes.status()).toBe(200);
      const body = (await listRes.json()) as { items: Array<{ id: number }> };
      expect(body.items.map((n) => n.id)).not.toContain(noteId);
    }
  });

  test("TC-SEC-109 API responses never expose passwordHash or bcrypt digests", async ({ request }) => {
    const admin = await apiLogin(request, ACCOUNTS.admin.email);
    const meRes = await request.get(`${BACKEND_URL}/api/v1/auth/me`, { headers: bearer(admin.accessToken) });
    const usersRes = await request.get(`${BACKEND_URL}/api/v1/users`, { headers: bearer(admin.accessToken) });

    for (const raw of [await meRes.text(), await usersRes.text()]) {
      expect(raw.toLowerCase()).not.toContain("passwordhash");
      expect(raw.toLowerCase()).not.toContain("password_hash");
      expect(raw).not.toContain("$2a$");
      expect(raw).not.toContain("$2b$");
    }
  });

  test("TC-SEC-110 HTML/script and SQL meta-characters are stored safely and rendered escaped in UI", async ({
    page,
    request,
  }) => {
    const email = uniqueEmail("xss");
    const recruit = await apiSignup(request, email, DEV_PASSWORD, "XSS Safe Recruit");

    // Store XSS and SQLi payloads via API (no 500)
    const taskRes = await request.post(`${BACKEND_URL}/api/v1/tasks`, {
      headers: bearer(recruit.accessToken),
      data: {
        title: XSS_PAYLOAD,
        description: SQLI_PAYLOAD,
        category: "ACCESS_SETUP",
      },
    });
    expect(taskRes.status()).toBe(201);
    const task = (await taskRes.json()) as { id: number; title: string; description: string };
    expect(task.title).toBe(XSS_PAYLOAD);
    expect(task.description).toBe(SQLI_PAYLOAD);

    const noteRes = await request.post(`${BACKEND_URL}/api/v1/notes`, {
      headers: bearer(recruit.accessToken),
      data: {
        title: XSS_PAYLOAD,
        body: SQLI_PAYLOAD,
        isPrivate: true,
      },
    });
    expect(noteRes.status()).toBe(201);
    const note = (await noteRes.json()) as { id: number; title: string; body: string };
    expect(note.title).toBe(XSS_PAYLOAD);
    expect(note.body).toBe(SQLI_PAYLOAD);

    // Search with SQL meta-characters returns 200 without 500
    const searchRes = await request.get(`${BACKEND_URL}/api/v1/notes?q=${encodeURIComponent(SQLI_PAYLOAD)}`, {
      headers: bearer(recruit.accessToken),
    });
    expect(searchRes.status()).toBe(200);

    // Track any unexpected JS alert/dialog executions
    let dialogCount = 0;
    page.on("dialog", async (dialog) => {
      dialogCount += 1;
      await dialog.dismiss();
    });

    const loginPage = new LoginPage(page);
    await loginPage.goto();
    await loginPage.login(email, DEV_PASSWORD);
    await new AppShell(page).expectSignedInAs("RECRUIT");

    // Verify Tasks UI renders <script>alert(1)</script> as literal escaped text
    await page.goto("/tasks");
    const taskRow = page.getByTestId(`task-row-${task.id}`);
    await expect(taskRow).toBeVisible();
    await expect(taskRow).toContainText(XSS_PAYLOAD);
    await expect(taskRow.locator("script")).toHaveCount(0);

    // Verify Notes UI renders <script>alert(1)</script> and SQLi text as literal escaped text
    await page.goto("/notes");
    const noteRow = page.getByTestId(`note-row-${note.id}`);
    await expect(noteRow).toBeVisible();
    await expect(noteRow).toContainText(XSS_PAYLOAD);
    await expect(noteRow).toContainText(SQLI_PAYLOAD);
    await expect(noteRow.locator("script")).toHaveCount(0);

    expect(dialogCount).toBe(0);
  });
});
