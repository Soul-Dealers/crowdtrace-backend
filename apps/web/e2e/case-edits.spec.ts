import { expect, test, type Locator, type Page } from '@playwright/test';
import { logIn, users } from './users';

// Seeded cases reported by the moderator account.
const APPROVED = 1000043;
const IN_REVIEW = 1000044;

/** 1x1 PNG; uploads are checked for real image content. */
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');

/** Clicks where a person would; the row's stretched link is what receives it, so skip the "is it covered" check. */
const clickCell = (cell: Locator) => cell.click({ force: true });

async function badge(page: Page, item: string) {
  const text = await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: item }).textContent();
  return Number(text?.match(/\d+/)?.[0] ?? 0);
}

test('a case waiting for review can be edited straight away', async ({ page }) => {
  await logIn(page, users.moderator);
  await page.goto(`/my/cases/${IN_REVIEW}`);
  await expect(page.getByRole('status')).toContainText('review');
  await page.getByRole('link', { name: 'Edit case' }).click();

  await page.getByLabel('Clothing when last seen').fill('Edited before approval');
  await page.getByLabel('Public contact number').fill('0240000000');
  await page.locator('input[type=file]').setInputFiles({ name: 'p.png', mimeType: 'image/png', buffer: PNG });
  await page.getByRole('button', { name: 'Save changes' }).click();

  await expect(page).toHaveURL(`/my/cases/${IN_REVIEW}`);
  await expect(page.getByText('Edited before approval')).toBeVisible();
});

test('an edit of a public case waits until a moderator accepts it', async ({ page, browser }) => {
  await logIn(page, users.moderator);
  await page.goto(`/my/cases/${APPROVED}/edit`);
  await page.getByLabel('Clothing when last seen').fill('Edited after approval');
  await page.getByLabel('Public contact number').fill('0240000000');
  await page.getByRole('button', { name: 'Send for review' }).click();
  await expect(page.getByRole('status')).toContainText('Changes in review');

  await page.goto(`/cases/${APPROVED}`);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await expect(page.getByText('Edited after approval')).toHaveCount(0);

  const admin = await (await browser.newContext()).newPage();
  await logIn(admin, users.admin);
  await admin.goto('/admin/review');
  await expect.poll(() => badge(admin, 'Review Queue')).toBeGreaterThan(0);
  const before = await badge(admin, 'Review Queue');
  await admin.getByRole('radio', { name: 'Edits' }).click();
  // Any cell opens the case, not only the name.
  await clickCell(admin.getByRole('row').filter({ hasText: 'Francesca Cormier' }).getByRole('cell').last());
  await expect(admin).toHaveURL(`/admin/cases/${APPROVED}`);
  await expect(admin.getByText('Edited after approval')).toBeVisible();
  await admin.getByRole('button', { name: 'Accept changes' }).click();
  await expect(admin.getByRole('heading', { name: 'Changes to review' })).toHaveCount(0);
  await expect.poll(() => badge(admin, 'Review Queue')).toBe(before - 1);

  await page.reload();
  await expect(page.getByText('Edited after approval')).toBeVisible();
});

test('clicking anywhere on an admin row opens it', async ({ page }) => {
  await logIn(page, users.admin);
  await page.goto('/admin/cases');
  await clickCell(page.getByRole('row').nth(1).getByRole('cell').last());
  await expect(page).toHaveURL(/\/admin\/cases\/\d+$/);

  await page.goto('/admin/verifications');
  await expect.poll(() => badge(page, 'Verifications')).toBeGreaterThan(0);
  await clickCell(page.getByRole('row').nth(1).getByRole('cell').first());
  await expect(page.getByRole('region', { name: /^Verification request from/ })).toBeVisible();
});
