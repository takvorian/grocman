import { BookingPage } from '../support/booking';
import { leaveTimeForImports, withImportsAlone } from '../support/exclusive';
import { Household } from '../support/household';
import { scan } from '../support/scanner';
import { expect, test } from '../support/test';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 60_000;
/** Products of the recorded Grocy behind gaps in its numbers, so in an empty GrocMan they have other ones. */
const [LENTILS, SYRUP] = [35, 36];
const NEVER_IN_GROCY = 999_999;
/** What Grocy prints behind the number on the label of a single stock entry. */
const STOCK_ENTRY = '5f0a8f0b8a1c2';

test.beforeEach(() => { leaveTimeForImports(OWN_TIME_MILLISECONDS); });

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
