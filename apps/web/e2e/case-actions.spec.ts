import { expect, test } from '@playwright/test';

test.describe('on a phone', () => {
  test.use({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true, permissions: ['clipboard-read', 'clipboard-write'] });

  test('the number can be called or copied, and the case shared by link, WhatsApp or SMS', async ({ page }) => {
    await page.goto('/cases/1000004');
    const name = await page.getByRole('heading', { level: 1 }).textContent();
    const clipboard = () => page.evaluate(() => navigator.clipboard.readText());

    const call = page.getByRole('link', { name: /^Call / });
    await expect(call).toBeVisible();
    const number = (await call.getAttribute('href'))!.replace('tel:', '');
    await page.getByRole('button', { name: /^Copy / }).click();
    await expect.poll(async () => (await clipboard()).replace(/\s/g, '')).toBe(number);

    await page.getByRole('button', { name: 'Share' }).click();
    const sheet = page.getByRole('dialog', { name: 'Share this case' });
    const message = `Have you seen ${name}? ${page.url()}`;
    expect(new URL((await sheet.getByRole('link', { name: 'WhatsApp' }).getAttribute('href'))!).searchParams.get('text')).toBe(message);
    expect(await sheet.getByRole('link', { name: 'SMS' }).getAttribute('href')).toBe(`sms:?&body=${encodeURIComponent(message)}`);
    await sheet.getByRole('button', { name: 'Copy link' }).click();
    await expect(sheet.getByText('Link copied')).toBeVisible();
    expect(await clipboard()).toBe(page.url());

    await page.mouse.click(180, 40); // the dimmed page behind the sheet
    await expect(sheet).toBeHidden();
  });
});

test('on a desktop there is no Call or SMS', async ({ page }) => {
  await page.goto('/cases/1000004');
  await page.getByRole('button', { name: 'Share' }).click();
  await expect(page.getByRole('link', { name: 'WhatsApp' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'SMS' })).toBeHidden();
  await page.keyboard.press('Escape');
  await expect(page.getByRole('dialog', { name: 'Share this case' })).toBeHidden();
  await expect(page.getByRole('link', { name: /^Call / })).toBeHidden();
});
