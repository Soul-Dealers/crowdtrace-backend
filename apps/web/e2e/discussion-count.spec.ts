import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

// A case no other spec comments on: moderation.spec posts on 1000004 in a parallel worker, which would bump the count.
const CASE = '/cases/1000005';

test('the discussion heading shows how many top-level comments the case has', async ({ page }) => {
  await logIn(page, users.user);
  await page.goto(CASE);
  const badge = page.getByRole('heading', { name: /^Discussions and updates/ }).getByTestId('comment-count');
  await expect(badge).toHaveText(/^\d+$/);
  const before = Number(await badge.innerText());

  await page.getByLabel('Share what you saw').fill(`Count check ${Date.now()}`);
  await page.getByRole('button', { name: 'Post', exact: true }).click();

  await expect(badge).toHaveText(String(before + 1));
  await expect(badge).toHaveAccessibleName(`${before + 1} comments`);
});

test('the comment box starts one line, grows as you type, and keeps Post below it', async ({ page }) => {
  await logIn(page, users.user);
  await page.goto(CASE);
  const box = page.getByLabel('Share what you saw');
  const post = page.getByRole('button', { name: 'Post', exact: true });
  const height = async () => (await box.boundingBox())!.height;
  const oneLine = await height();
  expect(oneLine).toBeLessThan(48);
  const x = (await post.boundingBox())!.x;

  await box.fill('First line\nSecond line\nThird line');
  expect(await height()).toBeGreaterThan(oneLine * 2);
  const [field, button] = [(await box.boundingBox())!, (await post.boundingBox())!];
  expect(button.y).toBeGreaterThanOrEqual(field.y + field.height);
  expect(button.x).toBe(x);

  await box.fill('');
  expect(await height()).toBe(oneLine);
});
