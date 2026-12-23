import { expect, test, type Browser, type Page } from '@playwright/test';
import { logIn, users } from './users';

/**
 * Seeded approved MISSING cases whose reporters are active seeded users; one case per test so parallel tests never
 * share bars, lists or the hide-areas setting.
 */
const CASES = {
  credible: { id: 1000019, reporter: 'mossiemccullough0979_9@example.com' },
  overruled: { id: 1000030, name: 'Eden Roob', reporter: 'malloryratke6362_14@example.com' },
  hidden: { id: 1000035, reporter: 'deltaroob2200_17@example.com' },
};

/** A valid 1x1 PNG, so the upload passes the server's content checks. */
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP438AAAAQBAYDFKhhdAAAAAElFTkSuQmCC',
  'base64',
);

/** A stand-in signed storage link for the family's photo preview. */
const SIGNED = 'https://photos.test/sighting.png';

/** Today's "d MMM" as the public list shows it; Accra is on UTC. */
const today = new Date().toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' });

async function signedIn(browser: Browser, email: string) {
  const page = await (await browser.newContext()).newPage();
  await logIn(page, email);
  return page;
}

async function guest(browser: Browser) {
  return (await browser.newContext()).newPage();
}

function sightingsPanel(page: Page) {
  return page.locator('section').filter({
    has: page.getByRole('heading', { name: 'Sightings, last 14 days' }),
  });
}

/** Sends a sighting with one photo and returns the uploaded photo's file id. */
async function sendSighting(page: Page, caseId: number, area: string): Promise<number> {
  await page.goto(`/cases/${caseId}`);
  await page.getByRole('button', { name: 'I saw them' }).click();
  const form = page.getByRole('form', { name: 'Report a sighting' });
  await form.getByLabel('Region').selectOption('ASHANTI');
  await form.getByLabel('Area', { exact: true }).fill(area);
  await form.getByLabel('What you saw').fill('Walking towards the station in a blue shirt.');
  await form.getByLabel('Photos').setInputFiles({ name: 'seen.png', mimeType: 'image/png', buffer: PNG });
  const upload = page.waitForResponse((r) => r.url().includes('/api/user/case-files') && r.ok());
  await form.getByRole('button', { name: 'Send sighting' }).click();
  const fileId: number = (await (await upload).json()).data.id;
  await expect(page.getByText('Thanks — the family and moderators will check it.')).toBeVisible();
  return fileId;
}

function sightingItem(page: Page, area: string) {
  return page.getByRole('listitem').filter({ hasText: area });
}

async function markCredible(page: Page, area: string, publicArea: string) {
  const item = sightingItem(page, area);
  await item.getByRole('button', { name: 'Credible', exact: true }).click();
  await item.getByLabel('Area shown publicly').fill(publicArea);
  await item.getByRole('button', { name: 'Mark credible' }).click();
  await expect(item.getByText(`Marked credible · ${publicArea}`, { exact: true })).toBeVisible();
}

test('a sighting stays private until the family marks it credible', async ({ browser }) => {
  const { id, reporter } = CASES.credible;
  const area = `Near the old fire station ${Date.now()}`;

  const sender = await signedIn(browser, users.user);
  const fileId = await sendSighting(sender, id, area);
  const mine = sender.getByRole('list', { name: 'Your sightings' });
  await expect(mine.getByRole('listitem')).toHaveCount(1);
  await expect(mine).toContainText('Received');

  const visitor = await guest(browser);
  await visitor.goto(`/cases/${id}`);
  await expect(sightingsPanel(visitor).getByText('No checked sightings yet.')).toBeVisible();
  await expect(sightingsPanel(visitor).getByRole('img')).toHaveAttribute('aria-label', /, 0 in total$/);
  await expect(visitor.getByText(area)).toHaveCount(0);

  const family = await signedIn(browser, reporter);
  // The E2E backend keeps files in memory and cannot sign links, so only storage is stood in for.
  const linkRequests: string[] = [];
  await family.route(`**/api/user/cases/${id}/sightings/*/photos/*/url`, (route) => {
    linkRequests.push(new URL(route.request().url()).pathname);
    return route.fulfill({ json: { success: true, data: { url: SIGNED, expiresAt: '2099-01-01T00:00:00Z' } } });
  });
  await family.route(`${SIGNED}*`, (route) => route.fulfill({ contentType: 'image/png', body: PNG }));
  await family.goto(`/my/cases/${id}`);
  await expect(family.getByRole('heading', { name: 'Sightings' })).toBeVisible();
  await expect(sightingItem(family, area).locator(`img[src="${SIGNED}"]`)).toBeVisible();
  expect(linkRequests.length).toBeGreaterThan(0);
  expect(linkRequests.every((path) => path.endsWith(`/photos/${fileId}/url`))).toBe(true);
  await markCredible(family, area, 'Adum, Kumasi');

  await visitor.reload();
  const panel = sightingsPanel(visitor);
  await expect(panel.getByRole('listitem')).toHaveText([`Adum, Kumasi · ${today}`]);
  await expect(panel.getByRole('img')).toHaveAttribute('aria-label', /, 1 in total$/);
  await expect(visitor.getByText(area)).toHaveCount(0);
  await expect(visitor.locator(`img[src*="/photos/${fileId}"]`)).toHaveCount(0);
  await expect(visitor.locator('img[src*="sightings"]')).toHaveCount(0);

  await sender.reload();
  const checked = sender.getByRole('list', { name: 'Your sightings' });
  await expect(checked).toContainText('This helped. Thank you.');
  await expect(checked).not.toContainText('Received');
  await expect(checked).not.toContainText('Adum, Kumasi');
});

test('a moderator overrules the family and the family is told', async ({ browser }) => {
  const { id, name, reporter } = CASES.overruled;
  const area = `By the lorry park ${Date.now()}`;

  const sender = await signedIn(browser, users.user);
  await sendSighting(sender, id, area);

  const moderator = await signedIn(browser, users.moderator);
  await moderator.goto('/admin/sightings');
  const queued = moderator.getByRole('listitem').filter({ hasText: name });
  await expect(queued.first()).toBeVisible();

  const family = await signedIn(browser, reporter);
  await family.goto(`/my/cases/${id}`);
  const item = sightingItem(family, area);
  await item.getByRole('button', { name: 'Not credible' }).click();
  await item.getByLabel('Reason for the sender (optional)').selectOption('Probably someone else');
  await item.getByRole('button', { name: 'Mark not credible' }).click();
  await expect(item.getByText('Marked not credible · Probably someone else', { exact: true })).toBeVisible();

  await sender.goto('/notifications');
  await sender.getByRole('button', { name: `Your sighting of ${name} was checked` }).first().click();
  await expect(sender).toHaveURL('/sightings');
  await expect(sightingItem(sender, area)).toContainText('Probably someone else');

  await moderator.goto('/admin/sightings');
  await moderator.getByLabel('Case number').fill(String(id));
  await moderator.getByRole('button', { name: 'Open', exact: true }).click();
  await expect(sightingItem(moderator, area).getByText(/^Marked not credible/)).toBeVisible();
  await expect(sightingItem(moderator, area).getByText(/^Sender: Member since .* helped$/)).toBeVisible();
  await expect(item.getByText(/Member since/)).toHaveCount(0);
  await markCredible(moderator, area, 'Kejetia, Kumasi');

  await family.goto('/notifications');
  const notice = family.getByRole('button', { name: /A moderator changed a sighting check on your case/ });
  await expect(notice.first()).toBeVisible();
  await notice.first().click();
  await expect(family).toHaveURL(new RegExp(`/my/cases/${id}#sightings$`));
  await expect(sightingItem(family, area).getByText('Marked credible · Kejetia, Kumasi', { exact: true })).toBeVisible();
});

test('hidden areas show dates only', async ({ browser }) => {
  const { id, reporter } = CASES.hidden;
  const area = `Behind the chapel ${Date.now()}`;

  const family = await signedIn(browser, reporter);
  await family.goto(`/my/cases/${id}`);
  const hide = family.getByRole('switch', { name: 'Hide sighting areas on the public page' });
  await hide.click();
  await expect(hide).toBeChecked();

  const sender = await signedIn(browser, users.user);
  await sendSighting(sender, id, area);

  await family.reload();
  await expect(family.getByRole('switch', { name: 'Hide sighting areas on the public page' })).toBeChecked();
  await markCredible(family, area, 'Adum, Kumasi');

  await sender.goto('/sightings');
  await expect(sightingItem(sender, area)).toContainText('Checked');
  await expect(sightingItem(sender, area)).not.toContainText('helped');

  const visitor = await guest(browser);
  await visitor.goto(`/cases/${id}`);
  const panel = sightingsPanel(visitor);
  await expect(panel.getByRole('listitem')).toHaveText([today]);
  await expect(panel.getByRole('img')).toHaveAttribute('aria-label', /, 1 in total$/);
  await expect(visitor.getByText('Adum, Kumasi')).toHaveCount(0);

  // Only signed-in users send sightings.
  await visitor.getByRole('button', { name: 'I saw them' }).click();
  await expect(visitor).toHaveURL(/\/login$/);
});
