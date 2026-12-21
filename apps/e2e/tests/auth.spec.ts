import { expect, test } from '@playwright/test';
import { DEMO_USERS, logIn, uniqueSuffix } from './fixtures';

test('a new user signs up as a recruit and lands on their dashboard', async ({ page }) => {
  const suffix = uniqueSuffix();
  await page.goto('/signup');
  await page.getByLabel('Full name').fill(`E2E Signup ${suffix}`);
  await page.getByLabel('Email').fill(`e2e-signup-${suffix}@example.com`);
  await page.getByLabel('Password', { exact: true }).fill('E2E-Signup-Pass-1');
  await page.getByLabel('Confirm password').fill('E2E-Signup-Pass-1');
  await page.getByLabel('Department').fill('Engineering');
  await page.getByRole('button', { name: 'Create account' }).click();

  await expect(page).toHaveURL(/\/dashboard/);
  await expect(page.getByRole('heading', { name: 'Welcome, E2E' })).toBeVisible();
  await expect(page.getByRole('navigation', { name: 'Main' }).getByRole('link')).toHaveText([
    'Dashboard',
    'Tasks',
    'Issues',
    'Feedback',
    'Notes',
    'Reports',
    'Profile',
  ]);
});

test('wrong credentials show an error and stays on the login page', async ({ page }) => {
  // The API counts failed logins per IP (5 per 15 minutes), and every E2E test logs in from the
  // same address. Answering this one login in the browser keeps the suite from locking itself out.
  await page.route('**/api/v1/auth/login', (route) =>
    route.fulfill({
      status: 401,
      json: { error: { code: 'UNAUTHENTICATED', message: 'Invalid email or password' } },
    }),
  );
  await page.goto('/login');
  await page.getByLabel('Email').fill(`e2e-nobody-${uniqueSuffix()}@example.com`);
  await page.getByLabel('Password').fill('not-the-right-password');
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page.getByRole('alert')).toContainText(/invalid email or password/i);
  await expect(page).toHaveURL(/\/login/);
});

test('a session survives a reload and ends on logout', async ({ page }) => {
  await logIn(page, 'recruit');
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Welcome, Nimal' })).toBeVisible();

  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL(/\/login/);
  await page.goto('/dashboard');
  await expect(page).toHaveURL(/\/login\?next=/);
});

test('signed-out visitors are sent to log in and returned afterwards', async ({ page }) => {
  await page.goto('/reports');
  await expect(page).toHaveURL(/\/login\?next=/);
  await page.getByLabel('Email').fill(DEMO_USERS.recruit.email);
  await page.getByLabel('Password').fill(DEMO_USERS.recruit.password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page).toHaveURL(/\/reports/);
  await expect(page.getByRole('heading', { name: 'Reports' })).toBeVisible();
});
