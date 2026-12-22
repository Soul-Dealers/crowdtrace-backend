import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

/** A dev-seed case closed on 2026-06-08 (UTC). */
const CLOSED_CASE = { id: 1000006, name: 'Hiram Tromp' };

test('a moderator finds a closed case by name and closing date, then opens it', async ({
  page,
}) => {
  await logIn(page, users.moderator);
  await page.getByRole('link', { name: 'All Cases' }).click();
  await expect(page.getByRole('heading', { name: 'All Cases' })).toBeVisible();
  await expect(page.getByLabel('Reporter email')).toHaveCount(0);

  await page.getByLabel('Find a case').fill('Hiram');
  await expect(page).toHaveURL(/q=Hiram/);
  await page.getByRole('button', { name: /^Filters/ }).click();
  await page
    .getByRole('group', { name: 'Outcome' })
    .getByRole('button', { name: 'Closed' })
    .click();
  await page.getByLabel('Closed from').fill('2026-06-01');
  await page.getByLabel('Closed to').fill('2026-06-30');

  await expect(page).toHaveURL(/caseStatus=CLOSED/);
  await expect(page).toHaveURL(/closedFrom=2026-06-01/);
  const row = page.getByRole('row').filter({ hasText: CLOSED_CASE.name });
  await expect(row).toHaveCount(1);

  // A range that ends before the closing date leaves it out.
  await page.getByLabel('Closed to').fill('2026-06-07');
  await expect(page.getByText('No cases match.')).toBeVisible();
  await page.getByLabel('Closed to').fill('2026-06-08');
  await expect(row).toHaveCount(1);

  await row.getByRole('link', { name: CLOSED_CASE.name }).click();
  await expect(page).toHaveURL(`/admin/cases/${CLOSED_CASE.id}`);
});

test('sorting by closing date lists only closed cases, and the view survives a reload', async ({
  page,
}) => {
  await logIn(page, users.moderator);
  await page.goto('/admin/cases?sort=CLOSED&direction=ASC');
  await expect(page.getByText('Only cases with a closed date are listed.')).toBeVisible();
  const outcomes = page.getByRole('row').locator('td:nth-child(6)');
  await expect(outcomes.first()).toBeVisible();
  for (const text of await outcomes.allInnerTexts()) expect(text).toBe('Closed');

  await page.reload();
  await expect(page.getByLabel('Sort by')).toHaveValue('CLOSED');
  await expect(page.getByLabel('Order')).toHaveValue('ASC');
});

test('a link that changes only the URL updates the shown filters', async ({ page }) => {
  await logIn(page, users.moderator);
  await page.goto('/admin/cases?caseStatus=CLOSED');
  await expect(page.getByRole('button', { name: 'Filters (1)' })).toBeVisible();

  await page.getByRole('link', { name: 'All Cases' }).click();
  await expect(page).toHaveURL('/admin/cases');
  await expect(page.getByRole('button', { name: 'Filters', exact: true })).toBeVisible();
});
