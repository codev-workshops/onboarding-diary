import { expect, test } from '@playwright/test';
import { logIn, uniqueSuffix } from './fixtures';

test('assigns a new recruit to a manager, then deactivates them', async ({ page, request }) => {
  const suffix = uniqueSuffix();
  const name = `E2E Recruit ${suffix}`;
  const email = `e2e-recruit-${suffix}@example.com`;
  const password = 'E2E-Recruit-Pass-1';
  const signup = await request.post('/api/v1/auth/signup', {
    data: {
      name,
      email,
      password,
      department: 'Design',
      startDate: new Date().toISOString().slice(0, 10),
    },
  });
  expect(signup.status()).toBe(201);
  const { accessToken } = (await signup.json()) as { accessToken: string };
  const asNewRecruit = { headers: { Authorization: `Bearer ${accessToken}` } };
  expect((await request.get('/api/v1/me', asNewRecruit)).status()).toBe(200);

  await logIn(page, 'admin');
  await page.goto('/admin/users');
  await page.getByLabel('Search').fill(suffix);
  await page.getByRole('link', { name }).click();
  await expect(page.getByRole('heading', { name })).toBeVisible();

  await page.getByLabel('Manager').selectOption({ label: 'Maya Perera' });
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByText(`Saved ${name}`)).toBeVisible();

  await page.getByRole('button', { name: 'Deactivate' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate' }).click();
  await expect(page.getByText(`${name} is deactivated and signed out`)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Reactivate' })).toBeVisible();

  // Deactivation signs the recruit out everywhere: their access token stops working at once.
  expect((await request.get('/api/v1/me', asNewRecruit)).status()).toBe(401);
});

test('reports on any recruit and sees every role in navigation', async ({ page }) => {
  await logIn(page, 'admin');
  await expect(page.getByRole('navigation', { name: 'Main' }).getByRole('link')).toHaveText([
    'Dashboard',
    'Recruits',
    'Reports',
    'Users',
    'Profile',
  ]);

  await page.goto('/reports');
  await page.getByLabel('Recruit').selectOption({ label: 'Nimal Silva' });
  await page.getByLabel('Report type').selectOption({ label: 'Issues' });
  await page.getByRole('button', { name: 'Preview' }).click();
  await expect(
    page.getByRole('region', { name: 'Report preview' }).getByRole('heading', { name: /^Issues/ }),
  ).toBeVisible();
  await expect(page).toHaveURL(/ownerId=.+type=issues|type=issues.+ownerId=/);
});
