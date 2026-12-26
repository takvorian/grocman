import type { Locator } from '@playwright/test';
import { numberIn, priceIn } from '../support/formats';
import type { NamedRecord, Unit } from '../support/masterData';
import { expect, test } from '../support/test';
import { uniqueBarcode, uniqueName } from '../support/unique';

const WRITER = { permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'] } as const;

test('Q-QA-5 FM-U-3 D40 W04.3 W04.4: the barcode comes before the product and the product before the global conversion',
  async ({ app, masterData, page, t, users }) => {
  await users.signedIn(WRITER);
  const [gram, bag] = await Promise.all([masterData.shippedUnit('GRAM'), masterData.unit('Bag', 'PACKAGE')]);
  const [ofAll, ofProduct, ofBarcode] = [1000, 750, 500];
  await masterData.globalConversion(bag, ofAll, gram);
  const product = await masterData.product(uniqueName('Flour'), gram, { purchaseUnitId: bag.id });
  const barcode = uniqueBarcode();
  const conversionTest = app.region('web.products.conversionTest.title');
  const optionOf = (unit: Unit) => t('web.units.conversion.unitOption', [unit.name, unit.abbreviation]);
  const grams = (amount: number) => `${numberIn('en', amount)} ${gram.abbreviation}`;

  /** What two bags hold, and by which conversion. */
  async function expectTwoBags(content: number, level: string): Promise<void> {
    await expect(conversionTest.getByText(
      t('web.units.conversions.equation', [`2 ${bag.abbreviation}`, grams(2 * content)]), { exact: true }))
      .toBeVisible();
    await expect(conversionTest.getByRole('list', { name: t('web.products.conversionTest.path'), exact: true })
      .getByRole('listitem')).toHaveText([t('web.products.conversionTest.multiply', [
      bag.name, gram.name, numberIn('en', content),
      t('web.units.conversions.equation', [`1 ${bag.name}`, grams(content)]),
      t(`common.enum.ResolutionLevel.${level}`)])]);
  }

  await test.step('without anything of its own the product converts globally', async () => {
    await page.goto(`/products/${product.id}?tab=conversions`);
    await app.field('web.products.conversionTest.amount', conversionTest).fill('2');
    await app.field('web.units.conversion.fromUnit', conversionTest).selectOption({ label: optionOf(bag) });
    await app.field('web.units.conversion.toUnit', conversionTest).selectOption({ label: optionOf(gram) });
    await app.button('web.products.conversionTest.convert', conversionTest).click();
    await expectTwoBags(ofAll, 'GLOBAL');
  });

  await test.step('its own conversion replaces the global one (W04.3)', async () => {
    await app.button('web.products.conversions.add').click();
    const dialog = app.dialog('web.products.conversions.newTitle', [product.name]);
    await app.field('web.units.conversion.fromUnit', dialog).selectOption({ label: optionOf(bag) });
    await app.field('web.units.conversion.factor', dialog).fill(String(ofProduct));
    await app.field('web.units.conversion.toUnit', dialog).selectOption({ label: optionOf(gram) });
    await app.button('web.form.save', dialog).click();
    await expect(dialog).toBeHidden();
    await expectTwoBags(ofProduct, 'PRODUCT');
  });

  await test.step('a barcode brings the content of its own package (W04.4, FM-P-4)', async () => {
    await app.tab('web.products.tab.barcodes').click();
    await app.button('web.products.barcodes.add').click();
    const dialog = app.dialog('web.products.barcodes.newTitle', [product.name]);
    await app.field('web.products.barcodes.code', dialog).fill(barcode);
    await app.field('web.products.barcodes.amount', dialog).fill(String(ofBarcode));
    await app.field('web.products.barcodes.unit', dialog).selectOption({ label: gram.name });
    await app.button('web.form.save', dialog).click();
    await expect(dialog).toBeHidden();
  });

  await test.step('with the barcode its content counts, without it still the conversion of the product', async () => {
    await app.tab('web.products.tab.conversions').click();
    await app.field('web.products.conversionTest.amount', conversionTest).fill('2');
    await app.field('web.products.conversionTest.barcode', conversionTest).selectOption({ label: barcode });
    await app.button('web.products.conversionTest.convert', conversionTest).click();
    await expectTwoBags(ofBarcode, 'BARCODE');
    await app.field('web.products.conversionTest.barcode', conversionTest)
      .selectOption({ label: t('web.products.conversionTest.noBarcode') });
    await app.button('web.products.conversionTest.convert', conversionTest).click();
    await expectTwoBags(ofProduct, 'PRODUCT');
  });
});

test('Q-QA-5 FM-PR-6 FM-U-3 W04.9: prices of different packages compare per kilogram and per package', async ({
  app, masterData, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const [gram, kilogram, bag, shop, market] = await Promise.all([masterData.shippedUnit('GRAM'),
    masterData.shippedUnit('KILOGRAM'), masterData.unit('Bag', 'PACKAGE'),
    masterData.store('Corner shop'), masterData.store('Market')]);
  const product = await masterData.product(uniqueName('Flour'), gram, { purchaseUnitId: bag.id });
  await masterData.conversionOf(product, bag, 750, gram);
  const barcode = uniqueBarcode();
  await masterData.barcode(product, barcode, { amount: 500, unit: gram });
  const table = app.region('web.products.prices.entries');
  const rowOf = (store: NamedRecord): Locator => table.getByRole('row')
    .filter({ has: page.getByRole('cell', { name: store.name, exact: true }) });

  /** Three bags for 9 euros; which bags, says the barcode. */
  async function record(store: NamedRecord, itsBarcode: string): Promise<void> {
    await app.button('web.products.prices.add').click();
    const dialog = app.dialog('web.products.prices.newTitle', [product.name]);
    await app.field('web.products.prices.store', dialog).selectOption({ label: store.name });
    await app.field('web.products.prices.barcode', dialog).selectOption({ label: itsBarcode });
    await app.field('web.products.prices.packPrice', dialog).fill('9');
    await app.field('web.products.prices.amount', dialog).fill('3');
    await app.field('web.products.prices.unit', dialog).selectOption({ label: bag.name });
    await app.button('web.form.save', dialog).click();
    await expect(dialog).toBeHidden();
  }

  /** The same price of both packages, told in the unit chosen. */
  async function expectPricesPer(unit: Unit, ofProduct: number, ofBarcode: number): Promise<void> {
    await expect(table.getByRole('columnheader', { name: t('web.products.prices.priceIn', [unit.name]), exact: true }))
      .toBeVisible();
    for (const [store, price] of [[shop, ofProduct], [market, ofBarcode]] as const) {
      await expect(rowOf(store).getByRole('cell', { name: priceIn('en', price), exact: true })).toBeVisible();
    }
  }

  await test.step('record a bag of the product and one with a barcode (FM-PR-3)', async () => {
    await page.goto(`/products/${product.id}?tab=prices`);
    await record(shop, t('web.products.prices.noBarcode'));
    await record(market, t('web.products.inUnit', [barcode, `500 ${gram.abbreviation}`]));
  });

  await test.step('per kilogram the bag of 500 g is dearer than that of 750 g', async () => {
    await app.field('web.products.prices.per').selectOption({ label: kilogram.name });
    await expectPricesPer(kilogram, 4, 6);
  });

  await test.step('per package both are told for the bag of the product (D44 d)', async () => {
    await app.field('web.products.prices.per')
      .selectOption({ label: t('web.products.prices.purchaseUnit', [bag.name]) });
    await expectPricesPer(bag, 3, 4.5);
  });
});
