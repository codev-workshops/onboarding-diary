import { expect, type Page, test } from '@playwright/test';
import { logIn } from './fixtures';

async function expectNoHorizontalScroll(page: Page): Promise<void> {
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow).toBeLessThanOrEqual(0);
}

const PAGES = ['/dashboard', '/tasks', '/issues', '/feedback', '/notes', '/reports', '/profile'];

test.describe('phone (390 px)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('uses bottom tabs and a "More" drawer, without sideways scrolling', async ({ page }) => {
    await logIn(page, 'recruit');
    const tabs = page.getByRole('navigation', { name: 'Tabs' });
    await expect(tabs).toBeVisible();
    await expect(page.getByRole('complementary')).toBeHidden();

    for (const path of PAGES) {
      await test.step(path, async () => {
        await page.goto(path);
        await page.waitForLoadState('networkidle');
        await expectNoHorizontalScroll(page);
      });
    }

    await tabs.getByRole('button', { name: 'More' }).click();
    const drawer = page.getByRole('dialog', { name: 'Navigation' });
    await drawer.getByRole('link', { name: 'Notes' }).click();
    await expect(drawer).toBeHidden();
    await expect(page.getByRole('heading', { name: 'Notes', level: 1 })).toBeVisible();
  });

  test('manager recruit pages fit the screen', async ({ page }) => {
    await logIn(page, 'manager');
    await page.goto('/recruits');
    await page.getByRole('link', { name: 'Nimal Silva' }).click();
    await expect(page.getByRole('heading', { name: 'Nimal Silva' })).toBeVisible();
    await expectNoHorizontalScroll(page);
  });
});

test.describe('tablet (800 px)', () => {
  test.use({ viewport: { width: 800, height: 1024 } });

  test('opens navigation from the menu button', async ({ page }) => {
    await logIn(page, 'admin');
    await expect(page.getByRole('navigation', { name: 'Tabs' })).toBeHidden();
    await page.getByRole('button', { name: 'Open menu' }).click();
    const drawer = page.getByRole('dialog', { name: 'Navigation' });
    await expect(drawer.getByRole('button', { name: 'Close menu' })).toBeFocused();
    await page.keyboard.press('Escape');
    await expect(drawer).toBeHidden();

    for (const path of ['/admin/users', '/recruits', '/reports']) {
      await page.goto(path);
      await page.waitForLoadState('networkidle');
      await expectNoHorizontalScroll(page);
    }
  });
});

test.describe('desktop (1280 px)', () => {
  test.use({ viewport: { width: 1280, height: 800 } });

  test('shows the sidebar and a skip link to the main content', async ({ page }) => {
    await logIn(page, 'recruit');
    await expect(
      page.getByRole('complementary').getByRole('navigation', { name: 'Main' }),
    ).toBeVisible();
    await expect(page.getByRole('button', { name: 'Open menu' })).toBeHidden();

    await page.keyboard.press('Tab');
    const skip = page.getByRole('link', { name: 'Skip to main content' });
    await expect(skip).toBeFocused();
    await expect(skip).toBeVisible();
    await page.keyboard.press('Enter');
    await expect(page.getByRole('main')).toBeFocused();
  });
});
