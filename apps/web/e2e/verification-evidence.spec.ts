import { expect, test } from '@playwright/test';
import { logIn, users } from './users';

/** An active seeded user with no badge or waiting request, used by no other spec. */
const APPLICANT = { email: 'lucianowuckert3370_15@example.com', name: 'Luciano Wuckert' };
const SIGNED = 'https://evidence.test/certificate.pdf';

test('an applicant uploads a certificate and a moderator opens it', async ({ browser }) => {
  const applicant = await (await browser.newContext()).newPage();
  await logIn(applicant, APPLICANT.email);
  await applicant.goto('/account');
  await applicant.getByLabel('Type').selectOption('NGO');
  await applicant.getByLabel('Evidence').setInputFiles({
    name: 'certificate.pdf',
    mimeType: 'application/pdf',
    buffer: Buffer.from('%PDF-1.7\n%%EOF\n'),
  });
  await applicant.getByRole('button', { name: 'Request' }).click();
  await expect(applicant.getByText('Verification request submitted.')).toBeVisible();
  // One request at a time, so the form goes away while this one waits.
  await expect(applicant.getByLabel('Evidence')).toHaveCount(0);

  const moderator = await (await browser.newContext()).newPage();
  // The E2E backend keeps files in memory and cannot sign links, so only storage is stood in for.
  await moderator.route('**/api/v1/admin/verification-requests/*/evidence/url*', (route) =>
    route.fulfill({
      json: { success: true, data: { url: SIGNED, expiresAt: '2099-01-01T00:00:00Z' } },
    }),
  );
  await moderator.route('https://evidence.test/**', (route) =>
    route.fulfill({ contentType: 'application/pdf', body: '%PDF-1.4' }),
  );
  await logIn(moderator, users.moderator);
  const all = moderator.waitForResponse((r) => r.url().includes('/verification-requests?') && r.ok());
  await moderator.route('**/api/v1/admin/verification-requests?*', (route) => {
    // The newest request is last in the queue; one big page keeps the test off the pager.
    const url = new URL(route.request().url());
    url.searchParams.set('size', '200');
    return route.continue({ url: url.href });
  });
  await moderator.goto('/admin/verifications');
  await all;
  const row = moderator.getByRole('row').filter({ hasText: APPLICANT.name });
  await expect(row).toContainText('PDF');
  await row.getByRole('button', { name: 'View' }).click();
  await moderator.getByRole('button', { name: 'Open PDF' }).click();

  const viewer = moderator.getByRole('dialog', { name: `Preview: Evidence from ${APPLICANT.name}` });
  await expect(viewer.locator(`iframe[src="${SIGNED}"]`)).toBeVisible();
});
