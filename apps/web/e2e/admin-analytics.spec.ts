import { expect, test, type Page } from '@playwright/test';
import { logIn, users } from './users';

/** Covers the dev seed's cases, which are spread over many regions. */
const SEEDED = '/admin/analytics?preset=custom&from=2025-01-01&to=2026-06-30';

const tile = (page: Page, name: string) => page.getByRole('group', { name, exact: true });

async function count(page: Page, name: string) {
  const text = await tile(page, name).getByTestId('stat-value').innerText();
  return Number(text.replace(/,/g, ''));
}

test('a moderator opens analytics from the side nav and sees the case numbers', async ({
  page,
}) => {
  await logIn(page, users.moderator);
  await page.getByRole('link', { name: 'Analytics' }).click();

  await expect(page).toHaveURL(/\/admin\/analytics/);
  await expect(page.getByRole('heading', { name: 'Analytics', exact: true })).toBeVisible();
  await expect(tile(page, 'Submitted').getByTestId('stat-value')).toHaveText(/^\d[\d,]*$/);
  await expect(page.getByRole('img', { name: /^Trend over/ }).first()).toBeVisible();
});

test('changing the range and region updates the numbers and the URL, and survives a reload', async ({
  page,
}) => {
  await logIn(page, users.moderator);
  await page.goto(SEEDED);
  await expect(page.getByLabel('Range')).toHaveValue('custom');
  await expect(page.getByLabel('From')).toHaveValue('2025-01-01');
  await expect(tile(page, 'Submitted').getByTestId('stat-value')).toHaveText(/^[1-9][\d,]*$/);
  const everywhere = await count(page, 'Submitted');

  await page.getByLabel('From').fill('2026-07-01');
  await expect(page.getByText('From must be on or before To.')).toBeVisible();
  await page.getByLabel('From').fill('2025-01-01');
  await expect(tile(page, 'Submitted').getByTestId('stat-value')).toHaveText(
    everywhere.toLocaleString('en-US'),
  );

  await page.getByLabel('Region').selectOption('GREATER_ACCRA');
  await expect(page).toHaveURL(/region=GREATER_ACCRA/);
  await expect.poll(() => count(page, 'Submitted')).toBeLessThan(everywhere);
  await expect(page.getByRole('region', { name: 'Retention' })).toContainText('All regions');

  await page.getByLabel('Range').selectOption('90d');
  await expect(page).toHaveURL(/preset=90d/);
  await expect(page).not.toHaveURL(/from=/);

  await page.reload();
  await expect(page.getByLabel('Range')).toHaveValue('90d');
  await expect(page.getByLabel('Region')).toHaveValue('GREATER_ACCRA');
  await expect(page.getByRole('region', { name: 'Retention' })).toContainText('All regions');
});

test('a registered user cannot open analytics', async ({ page }) => {
  await logIn(page, users.user);
  await expect(page.getByRole('link', { name: 'Analytics' })).toHaveCount(0);

  await page.goto('/admin/analytics');
  await expect(page.getByRole('heading', { name: 'No access' })).toBeVisible();
  await expect(tile(page, 'Submitted')).toHaveCount(0);
});
