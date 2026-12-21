import { expect, test } from '@playwright/test';
import { logIn, uniqueSuffix } from './fixtures';

test.beforeEach(async ({ page }) => {
  await logIn(page, 'recruit');
});

test('logs a task, updates its status and deletes it', async ({ page }) => {
  const title = `E2E task ${uniqueSuffix()}`;
  await page.goto('/tasks/new');
  await page.getByLabel('Category').selectOption({ label: 'Training' });
  await page.getByLabel('Title').fill(title);
  await page.getByLabel('Description (optional)').fill('Created by the Playwright suite.');
  await page.getByRole('button', { name: 'Add task' }).click();

  await expect(page).toHaveURL(/\/tasks(\?|$)/);
  await expect(page.getByText('Task added')).toBeVisible();
  const status = page.getByRole('combobox', { name: `Status of ${title}` });
  await status.selectOption({ label: 'Done' });
  await expect(page.getByText(`Marked "${title}" as done`)).toBeVisible();
  await expect(status).toHaveValue('DONE');

  await page.getByRole('link', { name: title, exact: true }).click();
  await expect(page.getByRole('heading', { name: title })).toBeVisible();
  await expect(page).toHaveTitle(`${title} · Onboarding Diary`);

  await page.goto('/tasks');
  await page.getByRole('button', { name: `Delete ${title}` }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete' }).click();
  await expect(page.getByText('Task deleted')).toBeVisible();
  await expect(page.getByRole('link', { name: title, exact: true })).toHaveCount(0);
});

test('logs an issue and resolves it with notes', async ({ page }) => {
  const title = `E2E issue ${uniqueSuffix()}`;
  await page.goto('/issues/new');
  await page.getByLabel('Severity').selectOption({ label: 'High' });
  await page.getByLabel('Title').fill(title);
  await page.getByLabel('Description').fill('The staging VPN profile is missing.');
  await page.getByRole('button', { name: 'Log issue' }).click();
  await expect(page.getByText('Issue logged')).toBeVisible();

  await page.getByRole('button', { name: `Resolve ${title}` }).click();
  const dialog = page.getByRole('dialog', { name: 'Resolve issue' });
  await dialog.getByLabel('Resolution notes').fill('IT issued a new VPN profile.');
  await dialog.getByRole('button', { name: 'Resolve' }).click();
  await expect(page.getByText(`Resolved "${title}"`)).toBeVisible();

  await page.getByRole('link', { name: title, exact: true }).click();
  await expect(page.getByText('IT issued a new VPN profile.')).toBeVisible();
});

test('adds feedback and a tagged Markdown note', async ({ page }) => {
  const suffix = uniqueSuffix();
  await page.goto('/feedback/new');
  await page.getByLabel('Subject').fill(`E2E feedback ${suffix}`);
  await page.getByText('Suggestion', { exact: true }).click();
  await page.getByLabel('Details').fill('A glossary of team acronyms would help.');
  await page.getByRole('button', { name: 'Add feedback' }).click();
  await expect(page.getByText('Feedback added')).toBeVisible();
  await expect(
    page.getByRole('link', { name: `E2E feedback ${suffix}`, exact: true }),
  ).toBeVisible();

  await page.goto('/notes/new');
  await page.getByLabel('Title').fill(`E2E note ${suffix}`);
  await page
    .getByLabel('Content', { exact: true })
    .fill('## Learned\n\n- **Deploys** go through CI');
  await page.getByLabel('Tags (optional)').fill('til');
  await page.getByLabel('Tags (optional)').press('Enter');
  await page.getByRole('button', { name: 'Add note' }).click();
  await expect(page.getByText('Note added')).toBeVisible();

  await page.getByRole('link', { name: `E2E note ${suffix}`, exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Learned' })).toBeVisible();
  await expect(page.locator('strong', { hasText: 'Deploys' })).toBeVisible();
});

test('cannot open manager or admin pages', async ({ page }) => {
  for (const path of ['/recruits', '/admin/users']) {
    await page.goto(path);
    await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible();
  }
});

test('previews and downloads their own report', async ({ page }) => {
  await page.goto('/reports');
  await expect(page.getByLabel('Recruit')).toHaveCount(0);
  await page.getByLabel('Report type').selectOption({ label: 'Combined' });
  await page.getByLabel('Include notes').click();
  await expect(page.getByLabel('Include notes')).toBeChecked();
  await page.getByRole('button', { name: 'Preview' }).click();

  const preview = page.getByRole('region', { name: 'Report preview' });
  await expect(preview.getByText('Nimal Silva · Engineering')).toBeVisible();
  await expect(preview.getByRole('heading', { name: /^Additional notes/ })).toBeVisible();

  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download PDF' }).click();
  expect((await download).suggestedFilename()).toMatch(
    /^onboarding-nimal-silva-combined-\d{4}-\d{2}-\d{2}_\d{4}-\d{2}-\d{2}\.pdf$/,
  );
});
