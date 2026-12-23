import { expect, test, type Locator } from '@playwright/test';
import { logIn, users } from './users';

const pdf = (name: string) => ({ name, mimeType: 'application/pdf', buffer: Buffer.from(`%PDF-1.4 ${name}`) });
const names = (input: Locator) =>
  input.evaluate((el: HTMLInputElement) => [...el.files!].map((file) => file.name));

test('files on the case form can be removed and replaced before submitting', async ({ page }) => {
  await logIn(page, users.user);
  await page.goto('/report');
  const reports = page.getByLabel('Police report');

  await reports.setInputFiles([pdf('wrong.pdf'), pdf('police.pdf')]);
  await page.getByRole('button', { name: 'Remove wrong.pdf' }).click();
  expect(await names(reports)).toEqual(['police.pdf']);

  await reports.setInputFiles(pdf('extra.pdf'));
  expect(await names(reports)).toEqual(['police.pdf', 'extra.pdf']);

  // With everything removed the report is missing again, so the form refuses to submit.
  await page.getByRole('button', { name: 'Remove police.pdf' }).click();
  await page.getByRole('button', { name: 'Remove extra.pdf' }).click();
  expect(await reports.evaluate((el: HTMLInputElement) => el.checkValidity())).toBe(false);
});

test('at most five photos are kept', async ({ page }) => {
  await logIn(page, users.user);
  await page.goto('/report');
  const photos = page.getByLabel('Photos');
  await photos.setInputFiles([1, 2, 3, 4, 5, 6].map((n) => ({ ...pdf(`${n}.png`), mimeType: 'image/png' })));
  await expect(page.getByText('You can attach at most 5 files.')).toBeVisible();
  expect(await names(photos)).toHaveLength(5);
});

test('files are locked while sending, and a retry does not upload them again', async ({ page }) => {
  await logIn(page, 'effiegleason1059_30@example.com');
  await page.goto('/account');
  let uploads = 0;
  let release = () => {};
  const held = new Promise<void>((resolve) => (release = resolve));
  await page.route('**/api/user/case-files', async (route) => {
    uploads++;
    await held;
    await route.fulfill({ status: 201, json: { data: { id: 1 } } });
  });
  await page.route('**/api/v1/verification-requests', (route) =>
    route.fulfill({ status: 503, contentType: 'application/problem+json', json: { status: 503, detail: 'Try again' } }),
  );
  await page.getByLabel('Evidence').setInputFiles(pdf('badge.pdf'));
  await page.getByRole('button', { name: 'Request' }).click();
  await expect(page.getByRole('button', { name: 'Remove badge.pdf' })).toBeDisabled();
  release();

  await expect(page.getByText('Try again')).toBeVisible();
  const retried = page.waitForRequest((r) => r.url().endsWith('/verification-requests') && r.method() === 'POST');
  await page.getByRole('button', { name: 'Request' }).click();
  await retried;
  expect(uploads).toBe(1);
});
