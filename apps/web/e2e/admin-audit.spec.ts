import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

/** A dev-seed case; opening its admin page records CASE.SENSITIVE_DETAILS_VIEWED. */
const CASE_ID = 1000006;

test("a super admin opens a case's history, sees their own view recorded, and follows it back", async ({
  page,
}) => {
  await logIn(page, users.admin);
  await page.goto(`/admin/cases/${CASE_ID}`);
  await page.getByRole('link', { name: 'History' }).click();

  await expect(page).toHaveURL(`/admin/audit?caseId=${CASE_ID}`);
  await expect(page.getByRole('link', { name: `case #${CASE_ID}`, exact: true })).toBeVisible();
  const row = page
    .getByRole('row')
    .filter({ hasText: 'CASE.SENSITIVE_DETAILS_VIEWED' })
    .filter({ hasText: users.admin })
    .first();
  await expect(row).toBeVisible();

  await row.getByRole('button', { name: 'Details' }).click();
  await expect(page.getByText('Event id')).toBeVisible();

  await row.getByRole('link', { name: `Case #${CASE_ID}` }).click();
  await expect(page).toHaveURL(`/admin/cases/${CASE_ID}`);
});

test('the audit log filters by action and keeps the filters in the URL', async ({ page }) => {
  await logIn(page, users.admin);
  // Record a view of our own; tests run in parallel and the seed has no audit events.
  await page.goto(`/admin/cases/${CASE_ID}`);
  await expect(page.getByRole('heading', { name: 'Hiram Tromp' })).toBeVisible();
  await page.getByRole('link', { name: 'Audit Log' }).click();
  await page.getByRole('button', { name: /^Filters/ }).click();
  await page.getByLabel('Actions').selectOption(['CASE.SENSITIVE_DETAILS_VIEWED']);

  await expect(page).toHaveURL(/action=CASE.SENSITIVE_DETAILS_VIEWED/);
  const actions = page.getByRole('row').locator('td:nth-child(3)');
  await expect(actions.first()).toBeVisible();
  for (const text of await actions.allInnerTexts())
    expect(text).toContain('CASE.SENSITIVE_DETAILS_VIEWED');
});

test('the users page opens with the search from the link', async ({ page }) => {
  await logIn(page, users.admin);
  await page.goto(`/admin/users?q=${encodeURIComponent(users.moderator)}`);
  await expect(page.getByLabel('Search users')).toHaveValue(users.moderator);
  await expect(page.getByRole('row').filter({ hasText: users.moderator })).toHaveCount(1);
});

test("moderators can't open the audit log", async ({ page }) => {
  await logIn(page, users.moderator);
  await expect(page.getByRole('link', { name: 'All Cases' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Audit Log' })).toHaveCount(0);
  await page.goto('/admin/audit');
  await expect(page.getByText('This page is for Super Admins only.')).toBeVisible();

  await page.goto(`/admin/cases/${CASE_ID}`);
  await expect(page.getByRole('heading', { name: 'Hiram Tromp' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'History' })).toHaveCount(0);
});

test('a link that changes only the URL updates the shown filters', async ({ page }) => {
  await logIn(page, users.admin);
  await page.goto('/admin/audit?actorRole=SYSTEM');
  await expect(page.getByRole('button', { name: 'Filters (1)' })).toBeVisible();

  await page.getByRole('link', { name: 'Audit Log' }).click();
  await expect(page).toHaveURL('/admin/audit');
  await expect(page.getByRole('button', { name: 'Filters', exact: true })).toBeVisible();
});
