import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

test.use({ viewport: { width: 390, height: 844 } });

test('on a phone, a followed case shows under Following until it is unfollowed', async ({ page }) => {
  await logIn(page, users.user);
  await page.getByTestId('home-still').locator('a[href^="/cases/"]').first().click();
  await expect(page).toHaveURL(/\/cases\/\d+$/);
  const path = new URL(page.url()).pathname;
  await page.getByRole('button', { name: 'Follow', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Following', exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Open menu' }).click();
  await page.getByRole('dialog', { name: 'Menu' }).getByRole('link', { name: 'Following' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Following' })).toBeVisible();
  await page.locator(`main a[href="${path}"]`).click();

  await page.getByRole('button', { name: 'Following', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Follow', exact: true })).toBeVisible();
  await page.goto('/following');
  await expect(page.getByText('No followed cases to show.')).toBeVisible();
});

test('a guest who opens Following is asked to sign in', async ({ page }) => {
  await page.goto('/following');
  await expect(page.getByText('Sign in to continue')).toBeVisible();
});
