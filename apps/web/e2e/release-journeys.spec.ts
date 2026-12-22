import { expect, test, type Browser } from '@playwright/test';
import { logIn, users } from './users';

/**
 * The blueprint's core end-to-end journeys (docs/blueprint.md, "End-to-End Scenarios"), driven through the real UI.
 * Seeded active users that no other spec touches, so parallel specs never share their cases or notifications.
 */
const REPORTER = 'bernieceeichmann1272_5@example.com';
const FOLLOWER = 'kayleylittle4041_6@example.com';

const PDF = Buffer.from('%PDF-1.7\n%%EOF\n', 'ascii');

async function signedIn(browser: Browser, email: string) {
  const page = await (await browser.newContext()).newPage();
  await logIn(page, email);
  return page;
}

test('a reported case is public only after a moderator approves it, then followers hear of status changes', async ({
  browser,
}) => {
  test.slow(); // Four people and about twenty steps: past the 30 s default against the dev server.
  const name = `Journey ${Date.now()}`;

  // Reporter: submit a case with the mandatory police report and consent.
  const reporter = await signedIn(browser, REPORTER);
  await reporter.goto('/report');
  await reporter.getByLabel('Full name').fill(name);
  await reporter.getByLabel('Age').fill('34');
  await reporter.getByLabel('Gender').selectOption('FEMALE');
  await reporter.getByLabel('Region').selectOption('GREATER_ACCRA');
  await reporter.getByLabel('Last seen date').fill(new Date().toISOString().slice(0, 10));
  await reporter.getByLabel('Last seen location').fill('Kaneshie Market, Accra');
  await reporter.getByLabel('Public contact number').fill('0240000000');
  await reporter.getByLabel('Physical description').fill('Tall, short hair');
  await reporter.getByLabel('Clothing when last seen').fill('Green dress');
  await reporter.getByLabel('What happened').fill('Left for the market and did not return');
  await reporter.getByLabel('Your relationship to them').fill('Sister');
  await reporter.getByLabel('Police report').setInputFiles({ name: 'report.pdf', mimeType: 'application/pdf', buffer: PDF });
  await reporter.getByRole('checkbox').check();
  await reporter.getByRole('button', { name: 'Submit for review' }).click();
  await reporter.waitForURL(/\/my\/cases\/\d+$/);
  const caseId = Number(reporter.url().split('/').pop());

  // Nothing is public before review.
  const visitor = await (await browser.newContext()).newPage();
  const refused = visitor.waitForResponse((r) => r.url().endsWith(`/api/public/cases/${caseId}`));
  await visitor.goto(`/cases/${caseId}`);
  expect((await refused).status()).toBe(404);
  // React Query retries the failed load three times (about 7 s) before showing the error.
  await expect(visitor.getByText('This case isn’t available.')).toBeVisible({ timeout: 15_000 });

  // Moderator: approve.
  const moderator = await signedIn(browser, users.moderator);
  await moderator.goto(`/admin/cases/${caseId}`);
  await moderator.getByRole('button', { name: 'Approve' }).click();
  await expect(moderator.getByRole('button', { name: 'Approve' })).toBeHidden();

  // Visitor: the case is now public, without the private details.
  await visitor.goto(`/cases/${caseId}`);
  await expect(visitor.getByRole('heading', { name })).toBeVisible();
  await expect(visitor.getByText('Sister')).toHaveCount(0);

  // Follower: follow the case.
  const follower = await signedIn(browser, FOLLOWER);
  await follower.goto(`/cases/${caseId}`);
  const follow = follower.getByRole('button', { name: /^Follow/ });
  await follow.click();
  await expect(follower.getByRole('button', { name: /^Following/ })).toHaveAttribute('aria-pressed', 'true');

  // Reporter: the person is found safe.
  await reporter.goto(`/my/cases/${caseId}`);
  await reporter.getByLabel('Case status').selectOption('FOUND_SAFE');
  await reporter.getByRole('button', { name: 'Update' }).click();
  await expect(reporter.getByText('Status updated.')).toBeVisible();

  // Follower: told in-app.
  await follower.goto('/notifications');
  await expect(follower.getByText(`${name} was marked`)).toBeVisible();
});
