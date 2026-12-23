import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

const PHONE = { width: 360, height: 740 };

test.describe('on a phone', () => {
  test.use({ viewport: PHONE });

  test('a guest sees Sign In, which offers to create an account', async ({ page }) => {
    await page.goto('/');
    await expect(page.getByRole('banner').getByRole('link', { name: 'Join' })).toBeHidden();
    await page.getByRole('banner').getByRole('link', { name: 'Sign In' }).click();
    await page.getByText('New here?').getByRole('link', { name: 'Create an account' }).click();
    await expect(page).toHaveURL('/signup');
  });

  test('the signed-in header fits, and Log out works from the menu', async ({ page }) => {
    await logIn(page, users.user);
    await expect(page.getByRole('link', { name: /^Notifications/ })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(PHONE.width);
    await page.getByRole('button', { name: 'Open menu' }).click();
    await page.getByRole('dialog', { name: 'Menu' }).getByRole('button', { name: 'Log out' }).click();
    await expect(page.getByRole('dialog', { name: 'Menu' })).toBeHidden();
    await expect(page.getByRole('banner').getByRole('link', { name: 'Sign In' })).toBeVisible();
  });
});

test('every page that sets a password can show and hide it', async ({ page }) => {
  for (const [path, toggles] of [['/signup', 1], ['/reset-password', 2]] as const) {
    await page.goto(path);
    await expect(page.getByRole('button', { name: 'Show password' })).toHaveCount(toggles);
  }
  const password = page.getByLabel('New password');
  await password.fill('Secret123!');
  await page.getByRole('button', { name: 'Show password' }).first().click();
  await expect(password).toHaveAttribute('type', 'text');
});

test('the verify page asks only for the code, and still knows the address', async ({ page }) => {
  await page.goto('/verify-otp?email=someone@example.com');
  await expect(page.getByLabel('Email')).toHaveCount(0);
  await expect(page.getByRole('main').getByRole('textbox')).toHaveCount(6);
  await page.route('**/api/v1/auth/resend-otp', (route) => route.fulfill({ json: {} }));
  const sent = page.waitForRequest('**/api/v1/auth/resend-otp');
  await page.getByRole('button', { name: 'Resend code' }).click();
  expect((await sent).postDataJSON()).toEqual({ email: 'someone@example.com' });

  await page.goto('/verify-otp');
  await expect(page.getByLabel('Email')).toBeVisible();
});

test('the report form shows a readable date and sends up to three contact numbers', async ({ page }) => {
  await logIn(page, users.user);
  await page.goto('/report');
  await expect(page.getByText('Select a date')).toBeVisible();
  await page.getByLabel('Last seen date').fill('2026-10-31');
  await page.getByLabel('Full name').click();
  await expect(page.getByText('31 Oct 2026')).toBeVisible();

  const add = page.getByRole('button', { name: 'Add another number' });
  await add.click();
  await add.click();
  await expect(add).toHaveCount(0);
  await page.getByLabel('Public contact number').fill('0245617720');
  await page.getByLabel('Contact number 2 (optional)').fill('0201234567');

  await page.getByLabel('Full name').fill('Ama Test');
  await page.getByLabel('Age').fill('20');
  await page.getByLabel('Gender').selectOption({ index: 1 });
  await page.getByLabel('Region').selectOption({ index: 1 });
  await page.getByLabel('Last seen location').fill('Accra');
  await page.getByLabel('Physical description').fill('Tall');
  await page.getByLabel('Clothing when last seen').fill('Blue shirt');
  await page.getByLabel('What happened').fill('Did not return');
  await page.getByLabel('Your relationship to them').fill('Sister');
  await page.getByLabel('Police report').setInputFiles({
    name: 'report.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4'),
  });
  await page.getByRole('checkbox').check();
  await page.route('**/api/user/case-files*', (route) => route.fulfill({ status: 201, json: { data: { id: 1 } } }));
  await page.route('**/api/user/cases', (route) => route.fulfill({ status: 201, json: { data: { caseId: 1 } } }));
  const sent = page.waitForRequest((r) => r.url().endsWith('/api/user/cases') && r.method() === 'POST');
  await page.getByRole('button', { name: 'Submit for review' }).click();
  expect((await sent).postDataJSON()).toMatchObject({
    lastSeenDate: '2026-10-31',
    publicContactNumber: '0245617720',
    additionalContactNumbers: ['0201234567'],
  });
});

test('a case lists every number, and marks its reporter as the author in replies', async ({ page }) => {
  const comment = (id: number, parentCommentId: number | null, displayName: string, caseAuthor: boolean) => ({
    id, parentCommentId, caseAuthor, body: `from ${displayName}`, createdAt: '2026-12-01T10:00:00',
    replyCount: parentCommentId ? 0 : 1, deleted: false, removed: false,
    author: { displayName, avatarSeed: `seed-${displayName}`, verified: false, badgeType: null },
  });
  await page.route(/\/api\/public\/cases\/1000004$/, async (route) => {
    const response = await route.fetch();
    const json = await response.json();
    json.data.additionalContactNumbers = ['0201234567'];
    await route.fulfill({ response, json });
  });
  await page.route(/\/cases\/1000004\/comments\?/, (route) => {
    const reply = route.request().url().includes('parentCommentId');
    const content = [reply ? comment(2, 1, 'Reporter', true) : comment(1, null, 'Stranger', false)];
    return route.fulfill({ json: { data: { content, size: 20, hasNext: false, nextCursor: null } } });
  });
  await page.goto('/cases/1000004');
  await expect(page.getByText('020 123 4567')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Copy 020 123 4567' })).toBeVisible();

  await page.getByRole('button', { name: 'Show replies (1)' }).click();
  await expect(page.getByText('from Reporter')).toBeVisible();
  await expect(page.getByText('Author', { exact: true })).toHaveCount(1);
});
