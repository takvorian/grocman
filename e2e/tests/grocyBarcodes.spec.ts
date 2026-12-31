import type { Locator } from '@playwright/test';
import { CRATES_PER_TRAY, PIECES_PER_CRATE } from '../grocy/household';
import { BookingPage } from '../support/booking';
import { leaveTimeForImports, withImportsAlone } from '../support/exclusive';
import { daysAfter, numberIn } from '../support/formats';
import { Household, named, ownRecords } from '../support/household';
import type { Unit } from '../support/masterData';
import { ProductPage } from '../support/productPage';
import { scan } from '../support/scanner';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 120_000;
/** Numbers of barcodes in the recorded Grocy. */
const [THREE_TINS, ONE_PACKAGE, ONE_BOTTLE, REPEATED] = [2, 6, 8, 13];

test.beforeEach(() => { leaveTimeForImports(OWN_TIME_MILLISECONDS); });

test('Q-QA-5 FM-IMP-3 FM-P-4 D40 W04.4 W19.4 W19.5: imported barcodes are on the page of their product, and a scan of '
  + 'one finds the product and proposes the package', async ({
  administrator, app, clock, grocy, page, t, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'STOCK_READ', 'STOCK_BOOK'] });
  const mark = uniqueMark();
  const household = Household.of(mark);
  const { unit: crate, location, steady, barcodes } = ownRecords(mark);

  // The run says of each barcode it leaves out, or without its content, why: `import` compares every word.
  const { run } = await withImportsAlone(async () =>
    grocy.import(household, { behaviour: 'UPDATE', ...await grocy.before() }));
  await household.expectBarcodes(administrator);

  const productPage = new ProductPage(app, 'en');
  const list = app.region('web.products.tab.barcodes');
  const row = (code: string): Locator => app.row(code, list);

  /** The barcode with store, note and content; the proposed abbreviation of a unit is its name. */
  async function expectBarcode(id: number, conversion?: string): Promise<void> {
    const { code, contents, store, note } = household.barcode(id);
    const shown = [...contents.map(({ amount, unit }) => `${numberIn('en', amount)} ${unit}`), store, note, conversion]
      .filter((text) => text !== undefined);
    for (const text of shown) {
      await expect(row(code).getByRole('cell', { name: text, exact: true })).toBeVisible();
    }
  }

  await test.step('a barcode with content, store and note; the content is the conversion of the package', async () => {
    await page.goto('/');
    await productPage.open(steady);
    await productPage.show('barcodes');
    await expectBarcode(barcodes.crate.id, t('web.units.conversions.equation',
      [`1 ${crate.name}`, `${PIECES_PER_CRATE} ${household.product(steady.id).stockUnit}`]));
    await expectBarcode(barcodes.tray.id, t('web.products.barcodes.reason.sameUnit', [crate.name]));
    await expectBarcode(barcodes.unsized.id, t('web.products.barcodes.reason.noContent'));
    // The one GrocMan refuses is not there.
    await productPage.expectNumber('barcodes', Object.keys(barcodes).length - 1);
  });

  await test.step('the recorded ones, without a content that contradicts the package (D40)', async () => {
    for (const id of [THREE_TINS, ONE_PACKAGE]) {
      await productPage.open({ name: household.barcode(id).product });
      await productPage.show('barcodes');
      await expectBarcode(id);
    }
    await productPage.open({ name: household.barcode(ONE_BOTTLE).product });
    await productPage.show('barcodes');
    await expectBarcode(ONE_BOTTLE, t('web.products.barcodes.reason.noContent'));
    await productPage.open({ name: household.barcode(REPEATED).product });
    await productPage.show('barcodes');
    await expect(list.getByText(t('web.list.empty'))).toBeVisible();
  });

  await test.step('the log says why, about each of them (FM-IMP-5)', async () => {
    const said = (await grocy.messages(run.id)).filter(({ entity, recordName }) =>
      entity === 'BARCODE' && recordName !== undefined);
    expect(said.map(({ code }) => code).toSorted()).toEqual(
      ['BARCODE_CONTENT_DIFFERS', 'BARCODE_CONTENT_DIFFERS', 'BARCODE_NOT_USABLE', 'BARCODE_REPEATED']);
  });

  const piece = await named<Unit>(administrator, '/units', household.product(steady.id).stockUnit);
  const stockPage = new StockPage(app, 'en', await named(administrator, '/products', steady.name), piece,
    { secondOf: (amount) => `${numberIn('en', amount / PIECES_PER_CRATE)} ${crate.name}` });

  for (const [code, packages, each] of [
    [barcodes.crate.code, 1, PIECES_PER_CRATE], [barcodes.tray.code, CRATES_PER_TRAY, PIECES_PER_CRATE]] as const) {
    await test.step(`a purchase begins with a scan, and another one is a package more: ${code}`, async () => {
      await page.goto('/');
      const purchase = await BookingPage.open(app, 'purchase');
      const amount = purchase.input('web.booking.amount.amount');
      const unit = purchase.input('web.booking.amount.unit').getByRole('option', { selected: true });
      await scan(page, code);
      await expect(purchase.root.getByText(steady.name, { exact: true })).toBeVisible();
      await expect(amount).toHaveValue(String(packages));
      await expect(unit).toHaveText(crate.name);
      await scan(page, code);
      await expect(page.getByText(t('web.bookings.purchase.scanRaised', [code, 1]))).toBeVisible();
      await expect(amount).toHaveValue(String(2 * packages));
      await expect(page.getByText(t('web.bookings.purchase.stockAmount',
        [stockPage.amount(2 * packages * each)]))).toBeVisible();
      await purchase.book(t('web.booking.done.row', [`${2 * packages} ${crate.name}`, steady.name]));
    });
  }

  await test.step('both purchases are in stock where the product is kept (W03)', async () => {
    const place = await named(administrator, '/locations', location.name);
    const today = clock.today();
    const bought = { location: place, purchasedOn: today,
      dueDate: daysAfter(today, household.product(steady.id).defaultDueDays ?? 0) };
    await stockPage.open();
    await stockPage.expectEntries([{ ...bought, amount: 2 * PIECES_PER_CRATE },
      { ...bought, amount: 2 * CRATES_PER_TRAY * PIECES_PER_CRATE }]);
  });
});
