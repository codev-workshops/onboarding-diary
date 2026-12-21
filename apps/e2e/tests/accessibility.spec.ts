import { expect, type Page, test } from '@playwright/test';
import { type DemoRole, expectNoA11yViolations, logIn } from './fixtures';

async function scan(page: Page, path: string): Promise<void> {
  await test.step(path, async () => {
    await page.goto(path);
    await page.waitForLoadState('networkidle');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expectNoA11yViolations(page);
  });
}

test('public pages have no serious accessibility violations', async ({ page }) => {
  for (const path of ['/login', '/signup']) await scan(page, path);
});

const PAGES: Record<DemoRole, string[]> = {
  recruit: [
    '/dashboard',
    '/tasks',
    '/tasks/new',
    '/issues',
    '/issues/new',
    '/feedback',
    '/feedback/new',
    '/notes',
    '/notes/new',
    '/reports',
    '/profile',
  ],
  manager: ['/dashboard', '/recruits', '/reports', '/profile'],
  admin: ['/dashboard', '/admin/users', '/recruits', '/reports'],
};

for (const role of ['recruit', 'manager', 'admin'] as const) {
  test(`${role} pages have no serious accessibility violations`, async ({ page }) => {
    await logIn(page, role);
    for (const path of PAGES[role]) await scan(page, path);
  });
}

test('recruit detail and entry pages have no serious accessibility violations', async ({
  page,
}) => {
  await logIn(page, 'manager');
  await page.goto('/recruits');
  await page.getByRole('link', { name: 'Nimal Silva' }).first().click();
  for (const tab of ['Tasks', 'Issues', 'Feedback', 'Notes']) {
    await test.step(tab, async () => {
      await page.getByRole('link', { name: tab, exact: true }).click();
      await page.waitForLoadState('networkidle');
      await expectNoA11yViolations(page);
    });
  }
});
