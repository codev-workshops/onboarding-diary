import { expect, test } from '@playwright/test';
import { logIn } from './fixtures';

test.beforeEach(async ({ page }) => {
  await logIn(page, 'manager');
});

test("views an assigned recruit's entries read-only", async ({ page }) => {
  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'Recruits' })
    .click();
  await page.getByRole('link', { name: 'Nimal Silva' }).click();
  await expect(page.getByRole('heading', { name: 'Nimal Silva' })).toBeVisible();
  await expect(page).toHaveURL(/\/recruits\/[\w-]+\/tasks/);

  const entryTabs = page.getByRole('navigation', { name: 'Entry types' });
  for (const tab of ['Tasks', 'Issues', 'Feedback', 'Notes']) {
    await entryTabs.getByRole('link', { name: tab, exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`/${tab.toLowerCase()}$`));
    await page.waitForLoadState('networkidle');
    await expect(
      page.getByRole('link', { name: /^(New task|Log issue|Add feedback|New note)$/ }),
    ).toHaveCount(0);
    await expect(page.getByRole('button', { name: /^(Edit|Delete|Resolve) / })).toHaveCount(0);
  }
});

test('cannot open recruit-only or admin pages', async ({ page }) => {
  for (const path of ['/tasks', '/admin/users']) {
    await page.goto(path);
    await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible();
  }
});

test('opens a report from the recruit page and downloads the CSV', async ({ page }) => {
  await page.goto('/recruits');
  await page.getByRole('link', { name: 'Nimal Silva' }).click();
  await page.getByRole('link', { name: 'Generate report' }).click();

  await expect(page.getByLabel('Recruit')).toHaveValue(/[\w-]{36}/);
  await page.getByLabel('Report type').selectOption({ label: 'Tasks' });
  await page.getByRole('button', { name: 'Preview' }).click();
  await expect(
    page.getByRole('region', { name: 'Report preview' }).getByRole('heading', { name: /^Tasks/ }),
  ).toBeVisible();

  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download CSV' }).click();
  expect((await download).suggestedFilename()).toMatch(/^onboarding-nimal-silva-tasks-.+\.csv$/);
});
