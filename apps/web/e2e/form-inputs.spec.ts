import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

test('the sign-up code has one box per digit and submits as one code', async ({ page }) => {
  await page.goto('/verify-otp?email=someone@example.com');
  const boxes = page.getByRole('group', { name: 'Code' }).getByRole('textbox');
  await expect(boxes).toHaveCount(6);

  await boxes.first().click();
  await page.keyboard.type('12a3456');
  await expect(boxes.nth(2)).toHaveValue('3');
  await expect(boxes.nth(5)).toHaveValue('6');

  // Backspace clears the last box, then steps back.
  await page.keyboard.press('Backspace');
  await page.keyboard.press('Backspace');
  await expect(boxes.nth(4)).toHaveValue('');
  await expect(boxes.nth(4)).toBeFocused();
  await page.keyboard.type('98');

  const sent = page.waitForRequest('**/api/v1/auth/verify-otp');
  await page.getByRole('button', { name: 'Verify' }).click();
  expect((await sent).postDataJSON()).toMatchObject({ code: '123498' });
});

test('a pasted code fills every box on the reset page', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write']);
  await page.goto('/reset-password?email=someone@example.com');
  const boxes = page.getByRole('group', { name: 'Reset code' }).getByRole('textbox');
  await page.evaluate(() => navigator.clipboard.writeText('654 321'));
  await boxes.nth(2).click();
  await page.keyboard.press('ControlOrMeta+V');
  for (const [i, d] of [...'654321'].entries()) await expect(boxes.nth(i)).toHaveValue(d);
});

test('the report contact number stops at 10 digits', async ({ page }) => {
  await logIn(page, users.user);
  await page.goto('/report');
  const phone = page.getByLabel('Public contact number');
  await phone.pressSequentially('024 561 7720 999');
  await expect(phone).toHaveValue('0245617720');
  await phone.fill('+233 24 561 7720');
  await expect(phone).toHaveValue('0245617720');
  await phone.fill('02456');
  expect(await phone.evaluate((el: HTMLInputElement) => el.validity.valid)).toBe(false);
});
