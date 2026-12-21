import AxeBuilder from '@axe-core/playwright';
import { expect, type Page } from '@playwright/test';

export type DemoRole = 'recruit' | 'manager' | 'admin';

export const DEMO_USERS: Record<DemoRole, { email: string; password: string; name: string }> = {
  recruit: {
    email: 'recruit@onboarding.local',
    password: requiredEnv('SEED_RECRUIT_PASSWORD'),
    name: 'Nimal Silva',
  },
  manager: {
    email: 'manager@onboarding.local',
    password: requiredEnv('SEED_MANAGER_PASSWORD'),
    name: 'Maya Perera',
  },
  admin: {
    email: 'admin@onboarding.local',
    password: requiredEnv('SEED_ADMIN_PASSWORD'),
    name: 'Admin User',
  },
};

function requiredEnv(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`${name} must be set (see .env.example)`);
  return value;
}

/** A suffix that keeps entries and sign-ups from parallel or repeated runs apart. */
export function uniqueSuffix(): string {
  return `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
}

export async function logIn(page: Page, role: DemoRole): Promise<void> {
  const user = DEMO_USERS[role];
  await page.goto('/login');
  await page.getByLabel('Email').fill(user.email);
  await page.getByLabel('Password').fill(user.password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page).toHaveURL(/\/dashboard/);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Welcome');
}

/** Fails on serious or critical WCAG 2.1 A/AA violations on the current page. */
export async function expectNoA11yViolations(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  const serious = results.violations
    .filter((v) => v.impact === 'serious' || v.impact === 'critical')
    .map((v) => ({
      id: v.id,
      help: v.help,
      targets: v.nodes.map((n) => n.target.join(' ')).slice(0, 5),
    }));
  expect(serious).toEqual([]);
}
