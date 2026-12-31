import type { Page } from '@playwright/test';
import { BookingPage } from '../support/booking';
import { IMPORT_WAITS_MILLISECONDS, withImportsAlone } from '../support/exclusive';
import { Household } from '../support/household';
import { expect, test } from '../support/test';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 60_000;
/** Products of the recorded Grocy behind gaps in its numbers, so in an empty GrocMan they have other ones. */
const [LENTILS, SYRUP] = [35, 36];
const NEVER_IN_GROCY = 999_999;
/** What Grocy prints behind the number on the label of a single stock entry. */
const STOCK_ENTRY = '5f0a8f0b8a1c2';

/**
 * A hand scanner: the page takes keys for a scan only if none comes more than 50 ms after the one before. Keys sent
 * one by one take longer now and then on a busy machine, so the browser gets all of them at once, where the focus is.
 *
 * This shows what becomes of a code that the page has recognised as a scan. It does not show that the timing of a real
 * scanner is recognised, that a field gets back what it had before the scan, or that the Enter at its end presses
 * nothing: keys made by a script type and press nothing anyway.
 */
async function scan(page: Page, code: string): Promise<void> {
  await page.evaluate((keys) => {
    for (const key of keys) {
      (document.activeElement ?? document.body)
        .dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    }
  }, Array.from(code).concat('Enter'));
}

test.describe.configure({ timeout: OWN_TIME_MILLISECONDS + IMPORT_WAITS_MILLISECONDS });

test('Q-QA-5 FM-QR-7 FM-QR-2 W19.4 W27.1: labels printed by Grocy still lead to their product', async ({
  app, grocy, page, t, users,
}) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK', 'MASTERDATA_READ'] });
  const household = Household.recorded;
  const [lentils, syrup] = [LENTILS, SYRUP].map((id) => household.product(id).name) as [string, string];
  await withImportsAlone(async () =>
    grocy.import(household, { behaviour: 'UPDATE', ...await grocy.before() }));
  const unknown = `grcy:p:${NEVER_IN_GROCY}`;
  const refusal = t('server.error.LABEL_NOT_FOUND');

  await test.step('typed into the product of a booking (W19.4)', async () => {
    await page.goto('/');
    const booking = await BookingPage.open(app, 'opening');
    const search = booking.input('web.booking.product.search');
    await search.fill(unknown);
    await app.button('web.booking.product.find').click();
    await expect(page.getByText(refusal)).toBeVisible();
    await search.fill(`grcy:p:${LENTILS}`);
    await app.button('web.booking.product.find').click();
    await expect(page.getByRole('main').getByText(lentils, { exact: true })).toBeVisible();
  });

  await test.step('typed and scanned on the page of the labels, also with a stock entry behind (W27.1)', async () => {
    await page.goto('/');
    await app.navigationLink('web.nav.labels').click();
    await app.field('web.labels.add.search').fill(`grcy:p:${LENTILS}`);
    await app.button('web.labels.add.submit').click();
    await expect(page.getByText(t('web.labels.add.added', [lentils, 1]))).toBeVisible();
    await scan(page, `grcy:p:${SYRUP}:${STOCK_ENTRY}`);
    await expect(page.getByText(t('web.labels.add.added', [syrup, 1]))).toBeVisible();
    await scan(page, unknown);
    await expect(page.getByText(refusal)).toBeVisible();
  });
});
