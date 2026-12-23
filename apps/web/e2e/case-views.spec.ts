import { expect, test, type Page } from '@playwright/test';

// Other tests open cases at the same time, so this counts the requests sent, never the exact total.
const views = (page: Page) => page.getByRole('main').getByText(/^[\d,]+ views?$/);

test('a case shows its views, and counts one per browser despite refreshes and extra tabs', async ({ page, context }) => {
  let sent = 0;
  context.on('request', (r) => { if (r.method() === 'POST' && r.url().endsWith('/views')) sent++; });

  const counted = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/views'));
  await page.goto('/cases/1000004');
  expect((await counted).status()).toBe(204);
  await expect(views(page)).not.toHaveText('0 views');

  await page.reload();
  await expect(views(page)).toBeVisible();
  const tab = await context.newPage();
  await tab.goto('/cases/1000004');
  await expect(views(tab)).toBeVisible();
  expect(sent).toBe(1);
});

test('a view that fails to send is tried again on the next visit', async ({ page }) => {
  await page.route(/\/views$/, (route) => route.fulfill({ status: 429 }), { times: 1 });
  const answer = () => page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/views'));
  const [failed] = await Promise.all([answer(), page.goto('/cases/1000004')]);
  expect(failed.status()).toBe(429);
  await expect.poll(() => page.evaluate(() => localStorage.getItem('viewed-case-1000004'))).toBeNull();
  const [counted] = await Promise.all([answer(), page.reload()]);
  expect(counted.status()).toBe(204);
});

test('view counts in the swipeable home cards do not make the page scroll sideways on a phone', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 740 });
  await page.goto('/');
  await expect(views(page).first()).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(360);
});
