import { test, expect, type Page, type APIRequestContext } from '@playwright/test';
import * as fs from 'fs';
import * as path from 'path';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080';
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'admin@onboardingdiary.local';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'Admin123!';
const CAPTURE = process.env.CAPTURE_SCREENSHOTS === '1';
const SCREENSHOT_DIR = path.resolve(process.cwd(), '../doc/screenshots');

async function maybeCapture(page: Page, filename: string) {
  if (!CAPTURE) return;
  fs.mkdirSync(SCREENSHOT_DIR, { recursive: true });
  await page.waitForTimeout(400);
  await page.screenshot({ path: path.join(SCREENSHOT_DIR, filename), fullPage: false });
}

async function apiLogin(request: APIRequestContext, email: string, password: string): Promise<string> {
  const res = await request.post(`${API_BASE}/api/auth/login`, {
    data: { email, password },
  });
  expect(res.ok(), `API login failed for ${email}: ${res.status()}`).toBeTruthy();
  const body = await res.json();
  return body.token as string;
}

async function uiLogin(page: Page, email: string, password: string) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign In' }).click();
  await page.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 15_000 });
}

async function uiSignOut(page: Page) {
  await page.getByRole('button', { name: 'Sign Out' }).click();
  await page.waitForURL(/\/login/, { timeout: 15_000 });
}

test.describe('V3 End-to-End & Print-to-PDF Suite (V3QA-01, V3RPT-01)', () => {
  test('full V3 journey across Admin, Recruit, Manager + print-to-PDF layout verification', async ({ page, request }) => {
    const suffix = Date.now().toString(36);
    const uniqueTag = `e2e-${suffix}`;
    const mgrEmail = `e2e-mgr-${suffix}@example.com`;
    const recEmail = `e2e-rec-${suffix}@example.com`;
    const password = 'StrongPassword1!';

    // 1. Seed isolated department, Manager & Recruit via API and Admin sets up AUTO checklist
    const adminToken = await apiLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    const authHeaders = { Authorization: `Bearer ${adminToken}` };

    const deptCreateRes = await request.post(`${API_BASE}/api/admin/departments`, {
      headers: authHeaders,
      data: {
        code: `E2E_${suffix.toUpperCase()}`,
        name: `E2E Dept ${suffix}`,
      },
    });
    expect(deptCreateRes.status()).toBe(201);
    const engDept = await deptCreateRes.json();

    let createdChecklistId: string | null = null;
    let createdChecklistVersion = 0;

    try {
    const catRes = await request.get(`${API_BASE}/api/task-categories?department_id=${engDept.id}`, { headers: authHeaders });
    expect(catRes.ok()).toBeTruthy();
    const categories = await catRes.json();
    const firstCat = categories.find((c: { active: boolean }) => c.active) ?? categories[0];

    // Sign up manager and activate in isolated department (never auto-claims existing recruits)
    await request.post(`${API_BASE}/api/auth/signup`, {
      data: { name: `E2E Manager ${suffix}`, email: mgrEmail, password },
    });
    const usersPage = await (await request.get(`${API_BASE}/api/admin/users?q=${encodeURIComponent(mgrEmail)}`, { headers: authHeaders })).json();
    const mgrUser = usersPage.content.find((u: { email: string }) => u.email.toLowerCase() === mgrEmail.toLowerCase());
    expect(mgrUser).toBeTruthy();
    const mgrPatch = await request.patch(`${API_BASE}/api/admin/users/${mgrUser.id}`, {
      headers: authHeaders,
      data: { role: 'MANAGER', departmentId: engDept.id, version: mgrUser.version },
    });
    expect(mgrPatch.ok()).toBeTruthy();

    // Admin creates an AUTO enabled checklist in the isolated department
    const clCreate = await request.post(`${API_BASE}/api/checklists`, {
      headers: authHeaders,
      data: {
        name: `Engineering Starter ${suffix}`,
        description: 'Automated onboarding starter checklist',
        departmentId: engDept.id,
        creationMode: 'AUTO',
        enabled: true,
        items: [
          {
            title: `Configure Local Environment ${suffix}`,
            description: 'Install JDK 17, Node 20 and clone repo',
            categoryId: firstCat.id,
            priority: 'HIGH',
            estimateHours: 2.0,
            dueInDays: 3,
            sortOrder: 0,
          },
          {
            title: `Review Architecture Guide ${suffix}`,
            description: 'Read ARCHITECTURE.md and domain model',
            categoryId: firstCat.id,
            priority: 'MEDIUM',
            estimateHours: 1.5,
            dueInDays: 5,
            sortOrder: 1,
          },
        ],
      },
    });
    expect(clCreate.status()).toBe(201);
    const createdChecklist = await clCreate.json();
    createdChecklistId = createdChecklist.id;
    createdChecklistVersion = createdChecklist.version;

    // Sign up recruit and activate with Engineering + Manager -> triggers AUTO checklist!
    await request.post(`${API_BASE}/api/auth/signup`, {
      data: { name: `E2E Recruit ${suffix}`, email: recEmail, password },
    });
    const recUsersPage = await (await request.get(`${API_BASE}/api/admin/users?q=${encodeURIComponent(recEmail)}`, { headers: authHeaders })).json();
    const recUser = recUsersPage.content.find((u: { email: string }) => u.email.toLowerCase() === recEmail.toLowerCase());
    expect(recUser).toBeTruthy();
    const recPatch = await request.patch(`${API_BASE}/api/admin/users/${recUser.id}`, {
      headers: authHeaders,
      data: { role: 'RECRUIT', departmentId: engDept.id, managerId: mgrUser.id, version: recUser.version },
    });
    expect(recPatch.ok()).toBeTruthy();

    // Seed recruit activity (manager tags checklist task, recruit logs 90 min, completes it, creates HIGH open issue & positive feedback)
    const mgrToken = await apiLogin(request, mgrEmail, password);
    const mgrHeaders = { Authorization: `Bearer ${mgrToken}` };
    const recToken = await apiLogin(request, recEmail, password);
    const recHeaders = { Authorization: `Bearer ${recToken}` };
    const recTasks = await (await request.get(`${API_BASE}/api/tasks`, { headers: recHeaders })).json();
    expect(recTasks.totalElements).toBeGreaterThanOrEqual(2);
    const firstTask = recTasks.content[0];

    const taggedTask = await (await request.patch(`${API_BASE}/api/tasks/${firstTask.id}`, {
      headers: mgrHeaders,
      data: { tags: ['onboarding', uniqueTag], version: firstTask.version },
    })).json();
    await request.post(`${API_BASE}/api/tasks/${firstTask.id}/time-entries`, {
      headers: recHeaders,
      data: { entryDate: new Date().toISOString().slice(0, 10), minutes: 90, note: 'Initial setup' },
    });
    const inProgTask = await (await request.patch(`${API_BASE}/api/tasks/${firstTask.id}`, {
      headers: recHeaders,
      data: { status: 'IN_PROGRESS', version: taggedTask.version },
    })).json();
    await request.patch(`${API_BASE}/api/tasks/${firstTask.id}`, {
      headers: recHeaders,
      data: { status: 'COMPLETED', version: inProgTask.version },
    });
    const issueCreated = await (await request.post(`${API_BASE}/api/issues`, {
      headers: recHeaders,
      data: {
        entryDate: new Date().toISOString().slice(0, 10),
        title: `VPN Access Approval ${suffix}`,
        description: 'Need VPN credentials for staging access',
        severity: 'HIGH',
        tags: ['access', uniqueTag],
      },
    })).json();
    await request.patch(`${API_BASE}/api/issues/${issueCreated.id}`, {
      headers: recHeaders,
      data: { status: 'OPEN', version: issueCreated.version },
    });

    const fbCreated = await (await request.post(`${API_BASE}/api/feedback`, {
      headers: recHeaders,
      data: {
        entryDate: new Date().toISOString().slice(0, 10),
        type: 'POSITIVE',
        subject: `Clear onboarding docs ${suffix}`,
        details: 'Starter checklist was very helpful',
      },
    })).json();
    await request.patch(`${API_BASE}/api/feedback/${fbCreated.id}`, {
      headers: recHeaders,
      data: { status: 'SUBMITTED', version: fbCreated.version },
    });

    // 2. ADMIN UI: Dashboard (System Row) & Manage Users & Checklists
    await uiLogin(page, ADMIN_EMAIL, ADMIN_PASSWORD);
    await expect(page.getByRole('heading', { name: 'Dashboard', level: 1 })).toBeVisible();
    await maybeCapture(page, 'admin-dashboard.png');

    await page.goto('/admin/users');
    await expect(page.getByRole('heading', { name: 'Manage Users' }).first()).toBeVisible();
    await maybeCapture(page, 'admin-manage-users.png');

    await page.goto('/checklists');
    await expect(page.getByText(`Engineering Starter ${suffix}`).first()).toBeVisible();
    await maybeCapture(page, 'checklists-page.png');

    await uiSignOut(page);

    // 3. RECRUIT UI: Dashboard (Checklist progress, Tag Cloud, Analytics charts), Task Log & Board, Global Search
    await uiLogin(page, recEmail, password);
    await expect(page.getByText(`Engineering Starter ${suffix}`).first()).toBeVisible();
    await expect(page.getByText('Task completion velocity').first()).toBeVisible();
    await maybeCapture(page, 'recruit-dashboard.png');

    await page.goto('/tasks');
    await expect(page.getByText(`Configure Local Environment ${suffix}`).first()).toBeVisible();
    await maybeCapture(page, 'recruit-task-log.png');

    // Switch to Task Board
    await page.getByRole('button', { name: 'Board view' }).click();
    await expect(page.getByText('Completed').first()).toBeVisible();
    await maybeCapture(page, 'recruit-task-board.png');

    // Global Search
    await page.goto(`/search?q=${encodeURIComponent(suffix)}`);
    await expect(page.getByText(`Configure Local Environment ${suffix}`).first()).toBeVisible();
    await expect(page.getByText(`VPN Access Approval ${suffix}`).first()).toBeVisible();
    await maybeCapture(page, 'global-search.png');

    await uiSignOut(page);

    // 4. MANAGER UI: Reports (Team Rollup, Open Risks, Feedback Themes) -> Recruit Progress Summary -> Print-to-PDF
    await uiLogin(page, mgrEmail, password);
    await page.goto('/reports');
    await expect(page.getByRole('heading', { name: 'Reports', level: 1 })).toBeVisible();

    // Switch report type to Team / Manager Rollup
    await page.getByLabel('Report type').click();
    await page.getByRole('option', { name: 'Team / Manager Rollup' }).click();
    await expect(page.getByText(`E2E Recruit ${suffix}`).first()).toBeVisible();
    await maybeCapture(page, 'manager-team-rollup.png');

    // Navigate to Recruit Progress Summary
    await page.goto(`/reports/progress/${recUser.id}`);
    await expect(page.getByText('Recruit Progress Summary').first()).toBeVisible();
    await expect(page.getByText(`E2E Recruit ${suffix}`).first()).toBeVisible();
    await expect(page.getByText('Tasks by category').first()).toBeVisible();
    await maybeCapture(page, 'recruit-progress-summary.png');

    // 5. V3RPT-01 Print-to-PDF verification
    await page.emulateMedia({ media: 'print' });

    // AppBar, Drawer, and no-print action buttons must be hidden in print media
    const appBarDisplay = await page.locator('.MuiAppBar-root').first().evaluate((el) => getComputedStyle(el).display);
    expect(appBarDisplay).toBe('none');

    const noPrintCount = await page.locator('.no-print').count();
    expect(noPrintCount).toBeGreaterThan(0);
    const firstNoPrintDisplay = await page.locator('.no-print').first().evaluate((el) => getComputedStyle(el).display);
    expect(firstNoPrintDisplay).toBe('none');

    // Repeating table header and report content must remain visible
    await expect(page.locator('table.print-layout > thead')).toBeVisible();
    await expect(page.getByText('Recruit Progress Summary').first()).toBeVisible();

    // Generate real A4 PDF via Chromium and verify valid PDF bytes
    const pdfBuffer = await page.pdf({ format: 'A4', printBackground: true });
    expect(pdfBuffer.length).toBeGreaterThan(5_000);
    expect(pdfBuffer.subarray(0, 5).toString('ascii')).toBe('%PDF-');

    await page.emulateMedia({ media: 'screen' });
    } finally {
      const cleanupToken = await apiLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
      const cleanupHeaders = { Authorization: `Bearer ${cleanupToken}` };
      if (createdChecklistId) {
        const disableRes = await request.patch(`${API_BASE}/api/checklists/${createdChecklistId}/enabled`, {
          headers: cleanupHeaders,
          data: { enabled: false, version: createdChecklistVersion },
        });
        expect(disableRes.ok()).toBeTruthy();
      }
      const deactivateRes = await request.post(`${API_BASE}/api/admin/departments/${engDept.id}/deactivate`, {
        headers: cleanupHeaders,
      });
      expect(deactivateRes.ok()).toBeTruthy();
    }
  });
});
