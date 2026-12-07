import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Browser, type Page } from '@playwright/test';
import { logIn, users } from './users';

/**
 * Automated accessibility smoke over the main screens, on desktop and phone widths. It fails on serious and
 * critical WCAG A/AA violations only; keyboard and screen-reader passes stay manual (docs/release/readiness.md).
 */
const APPROVED_CASE = 1000019; // A seeded approved MISSING case; this spec only adds uniquely named comments to it.

async function expectAccessible(page: Page, path?: string) {
  if (path) await page.goto(path);
  // Signed-in pages poll (unread count), so the network never goes idle. Wait for a heading and for every loading
  // placeholder (aria-busy / animate-pulse, the app's loading convention) to be gone.
  await page.locator('main').getByRole('heading').first().waitFor();
  await expect(page.locator('[aria-busy="true"], .animate-pulse')).toHaveCount(0);
  const { violations } = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  const blocking = violations
    .filter((v) => v.impact === 'serious' || v.impact === 'critical')
    .map((v) => `${v.id} (${v.impact}): ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`);
  expect(blocking, `${path ?? page.url()} has accessibility violations`).toEqual([]);
}

async function signedIn(browser: Browser, email: string) {
  const page = await (await browser.newContext()).newPage();
  await logIn(page, email);
  return page;
}

/** Posts a comment on the approved case and has another user report it, so the moderation queue has an entry. */
async function reportedComment(browser: Browser): Promise<string> {
  const text = `A11y check ${Date.now()} ${Math.random()}`;
  const author = await signedIn(browser, users.admin);
  await author.goto(`/cases/${APPROVED_CASE}`);
  await author.getByLabel('Share what you saw').fill(text);
  await author.getByRole('button', { name: 'Post', exact: true }).click();
  await expect(author.getByText(text)).toBeVisible();

  const reporter = await signedIn(browser, users.user);
  await reporter.goto(`/cases/${APPROVED_CASE}`);
  const comment = reporter.getByRole('listitem').filter({ hasText: text });
  await comment.getByRole('button', { name: 'Report' }).click();
  await comment.getByLabel('Harassment').check();
  await comment.getByRole('button', { name: 'Submit report' }).click();
  await expect(comment.getByRole('status')).toBeVisible();
  return text;
}

for (const [label, viewport] of [
  ['desktop', { width: 1280, height: 800 }],
  ['phone', { width: 390, height: 844 }],
] as const) {
  test.describe(label, () => {
    test.use({ viewport });

    test('public screens', async ({ page }) => {
      for (const path of ['/', '/cases', `/cases/${APPROVED_CASE}`, '/login', '/signup', '/forgot-password']) {
        await expectAccessible(page, path);
      }
    });

    test('signed-in screens', async ({ page }) => {
      await logIn(page, users.user);
      for (const path of ['/report', '/my/cases', '/notifications', '/account']) {
        await expectAccessible(page, path);
      }
    });

    test('moderator screens', async ({ page }) => {
      await logIn(page, users.moderator);
      for (const path of ['/admin/review', `/admin/cases/${APPROVED_CASE}`, '/admin/moderation/comments']) {
        await expectAccessible(page, path);
      }
    });

    test('moderator decision controls', async ({ browser }) => {
      test.slow(); // Three people: post, report, then review.
      const text = await reportedComment(browser);
      const moderator = await signedIn(browser, users.moderator);
      await moderator.setViewportSize(viewport);
      await moderator.goto('/admin/moderation/comments');
      const row = moderator.getByRole('listitem').filter({ hasText: text });
      await row.getByRole('button', { name: 'Review' }).click();
      await expect(row.getByRole('button', { name: 'Remove comment' })).toBeVisible();
      await expectAccessible(moderator);
    });
  });
}
