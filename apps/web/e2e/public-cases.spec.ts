import { expect, test } from '@playwright/test';

test('a visitor finds a missing person and opens their case', async ({ page }) => {
  await page.goto('/cases');
  const firstCase = page.locator('a[href^="/cases/"]').first();
  await expect(firstCase).toBeVisible();
  const href = await firstCase.getAttribute('href');

  await firstCase.click();

  await expect(page).toHaveURL(href!);
  await expect(page.getByRole('heading', { level: 1 })).not.toBeEmpty();
});

test('the home page shows each missing person once, with exact counts', async ({ page }) => {
  await page.goto('/');
  const recent = page.getByTestId('home-recent');
  await expect(recent.getByRole('heading', { name: 'Recently missing' })).toBeVisible();
  await expect(recent.locator('a[href^="/cases/"]')).toHaveCount(6);
  await expect(page.getByTestId('home-still').locator('a[href^="/cases/"]').first()).toBeVisible();
  await expect(page.getByTestId('home-safe').getByText('Found safe').first()).toBeVisible();

  const hrefs = await page.locator('[data-testid^="home-"] a[href^="/cases/"]').evaluateAll(
    (links) => links.map((link) => link.getAttribute('href')));
  expect(new Set(hrefs).size).toBe(hrefs.length);
  await expect(page.getByText('Open Cases').locator('..')).not.toContainText('+');
});

test('home sections show one row until expanded', async ({ page }) => {
  await page.goto('/');
  const cards = page.getByTestId('home-recent').locator('li');
  await expect(cards.nth(2)).toBeVisible();
  await expect(cards.nth(3)).toBeHidden();
  await page.getByTestId('home-recent').getByRole('button', { name: 'Show 3 more' }).click();
  await expect(cards.nth(5)).toBeVisible();
});

test('the case photo lines up with the bottom of the contact card', async ({ page }) => {
  await page.goto('/');
  await page.getByTestId('home-recent').locator('a[href^="/cases/"]').first().click();
  const contact = page.getByRole('heading', { level: 1 }).locator('xpath=..').locator('section').first();
  await expect(contact).toBeVisible();
  const photo = page.locator('main [role="img"], main img').first();
  const [a, b] = [await photo.boundingBox(), await contact.boundingBox()];
  expect(Math.abs(a!.y + a!.height - (b!.y + b!.height))).toBeLessThanOrEqual(2);
});
