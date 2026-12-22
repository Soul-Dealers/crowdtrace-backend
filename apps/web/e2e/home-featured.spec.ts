import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

/** An approved missing seeded case that no other spec changes. */
const CASE = 1000008;

test('a Super Admin features a case and it leads the home page until unfeatured', async ({ page }) => {
  await logIn(page, users.admin);
  await page.goto(`/admin/cases/${CASE}`);
  const panel = page.locator('section', { has: page.getByRole('heading', { name: 'Home page' }) });
  await panel.getByLabel(/Reason/).fill('Family appeal this week');
  await panel.getByRole('button', { name: 'Feature on home page' }).click();
  await expect(panel.getByTestId('feature-status')).toContainText('Featured until');

  await page.goto('/');
  const featured = page.getByTestId('home-featured');
  await expect(featured.locator(`a[href="/cases/${CASE}"]`)).toBeVisible();
  await expect(page.getByText('Family appeal this week')).toHaveCount(0);

  await page.goto(`/admin/cases/${CASE}`);
  await panel.getByRole('button', { name: 'Unfeature' }).click();
  await expect(panel.getByRole('button', { name: 'Feature on home page' })).toBeVisible();
  await page.goto('/');
  await expect(page.getByTestId('home-recent')).toBeVisible();
  await expect(page.locator(`[data-testid="home-featured"] a[href="/cases/${CASE}"]`)).toHaveCount(0);
});
