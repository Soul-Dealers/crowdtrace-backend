import { expect, test, type APIRequestContext, type Page } from '@playwright/test';

const API = 'http://localhost:18080/api/public/cases';
type Case = { id: number; fullName: string; region: string };

async function publicCases(request: APIRequestContext, params: Record<string, string> = {}) {
  const response = await request.get(API, { params });
  return (await response.json()).data.content as Case[];
}

/** The name searches the page sends for suggestions, which ask for 5 cases. */
function suggestionRequests(page: Page) {
  const names: (string | null)[] = [];
  page.on('request', (r) => {
    const url = new URL(r.url());
    if (r.method() === 'GET' && url.pathname === '/api/public/cases' && url.searchParams.get('size') === '5') {
      names.push(url.searchParams.get('name'));
    }
  });
  return names;
}

test('the top bar suggests cases once typing pauses, and a click opens the case', async ({ page, request }) => {
  const [target] = await publicCases(request);
  await page.goto('/');
  const asked = suggestionRequests(page);
  const box = page.getByRole('combobox', { name: 'Jump to a case or person' });

  await box.pressSequentially(target.fullName, { delay: 20 });
  const option = page.getByRole('option').filter({ hasText: target.fullName }).first();
  await expect(option).toBeVisible();
  expect(asked).toEqual([target.fullName]);

  const href = await option.getAttribute('href');
  await option.click();
  await expect(page).toHaveURL(href!);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(target.fullName);
  await expect(page.getByRole('listbox')).toBeHidden();
  await expect(box).toHaveValue('');
});

test('suggestions work from the keyboard', async ({ page, request }) => {
  const [target] = await publicCases(request);
  await page.goto('/');
  const box = page.getByRole('combobox', { name: 'Jump to a case or person' });
  await box.fill(target.fullName);
  const options = page.getByRole('option');
  await expect(options.first()).toBeVisible();

  await box.press('Escape');
  await expect(options).toHaveCount(0);
  await box.press('ArrowDown');
  await expect(options.first()).toBeVisible();

  // Up from the box wraps to the last option, "See all results".
  await box.press('ArrowUp');
  await expect(options.last()).toHaveAttribute('aria-selected', 'true');
  await box.press('Enter');
  await expect(page).toHaveURL((url) => url.pathname === '/cases' && url.searchParams.get('name') === target.fullName);

  await box.fill(`${target.fullName} `);
  await expect(options.first()).toBeVisible();
  const href = await options.first().getAttribute('href');
  await box.press('ArrowDown');
  await box.press('Enter');
  await expect(page).toHaveURL(href!);
});

test('hovering a suggestion does not change what Enter does', async ({ page, request }) => {
  const [target] = await publicCases(request);
  await page.goto('/');
  const box = page.getByRole('combobox', { name: 'Jump to a case or person' });
  await box.fill(target.fullName);
  await page.getByRole('option').first().hover();
  await box.press('Enter');
  await expect(page).toHaveURL((url) => url.pathname === '/cases' && url.searchParams.get('name') === target.fullName);
});

test('opening a suggestion in a new tab keeps the search', async ({ page, request, context }) => {
  const [target] = await publicCases(request);
  await page.goto('/');
  const box = page.getByRole('combobox', { name: 'Jump to a case or person' });
  await box.fill(target.fullName);
  const opened = context.waitForEvent('page');
  await page.getByRole('option').first().click({ modifiers: ['ControlOrMeta'] });
  await opened;
  await expect(box).toHaveValue(target.fullName);
});

test('suggestions on Browse Cases follow the filters', async ({ page, request }) => {
  const [target] = await publicCases(request);
  let other = '';
  for (const region of ['ASHANTI', 'VOLTA', 'NORTHERN', 'CENTRAL', 'GREATER_ACCRA']) {
    if ((await publicCases(request, { name: target.fullName, region })).length === 0) other = region;
  }
  expect(other).not.toBe('');

  await page.goto(`/cases?region=${other}`);
  const box = page.getByRole('combobox', { name: 'Search case or person' });
  await box.fill(target.fullName);
  await expect(page.getByText('No cases match that name.')).toBeVisible();

  await page.goto(`/cases?region=${target.region}`);
  await box.fill(target.fullName);
  await expect(page.getByRole('option').filter({ hasText: target.fullName }).first()).toBeVisible();
  await page.getByRole('option', { name: 'See all results' }).click();
  await expect(page).toHaveURL((url) =>
    url.searchParams.get('name') === target.fullName && url.searchParams.get('region') === target.region);
  await expect(page.getByRole('listbox')).toBeHidden();
});

test('fewer than three letters suggest nothing', async ({ page }) => {
  await page.goto('/');
  const asked = suggestionRequests(page);
  await page.getByRole('combobox', { name: 'Jump to a case or person' }).fill('am');
  await page.waitForTimeout(600); // Longer than the typing pause, so a request would have gone out.
  expect(asked).toEqual([]);
  await expect(page.getByRole('listbox')).toBeHidden();
});
