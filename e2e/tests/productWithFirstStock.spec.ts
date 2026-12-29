import { App } from '../support/app';
import { dateIn, daysAfter, numberIn, priceIn } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import { ProductCreation } from '../support/productCreation';
import { ProductPage } from '../support/productPage';
import { barcodeUnknownToService } from '../support/productService';
import { CURRENCY, INSTALLATION_LANGUAGE } from '../support/stack';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const BOOKER = { permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE',
  'JOURNAL_READ'], language: 'de' } as const;
/** Long enough that no entry of these tests is ever reported as expiring. */
const DUE_DAYS = 400;

test('Q-QA-5 W05.4 W05.5 W00.8 W04.1 W21.2 FM-P-4 FM-P-6 FM-K FM-BK-3 D66 D74 D81: a product is created with its '
  + 'first stock as the server has proposed it, counted in packages that only its barcode converts; "undo" takes the '
  + 'stock back and leaves the product', async ({ app, clock, context, masterData, page, stock, texts, users }) => {
  await users.signedIn(BOOKER);
  const german = app.in('de');
  const { t } = german;
  const [gram, pack, shelf] = await Promise.all([masterData.unit('Gram', 'WEIGHT'),
    masterData.unit('Pack', 'PACKAGE'), masterData.location('Shelf')]);
  const key = await stock.keyFor('INVENTORY',
    texts.in(INSTALLATION_LANGUAGE)('common.key.INVENTORY_REASON_INITIAL_STOCK'));
  const [name, barcode] = [uniqueName('Oat flakes'), barcodeUnknownToService()];
  const [packs, content] = [3, 500];
  const grams = packs * content;
  const inPacks = `${numberIn('de', packs)} ${pack.abbreviation}`;
  const subject = t('web.booking.done.row', [inPacks, name]);
  const creation = new ProductCreation(german);

  await test.step('enter the product with a barcode and what its package holds', async () => {
    await creation.open();
    await german.field('web.products.barcodes.code').fill(barcode);
    await german.field('web.products.name').fill(name);
    await german.field('web.products.storage.defaultLocation').selectOption({ label: shelf.name });
    await german.field('web.products.amounts.stockUnit').selectOption({ label: gram.name });
    await german.field('web.products.amounts.purchaseUnit').selectOption({ label: pack.name });
    await german.field('web.products.shelfLife.defaultDueDays').fill(String(DUE_DAYS));
    await german.field('web.products.barcodes.amount').fill(String(content));
    await german.field('web.products.barcodes.unit').selectOption({ label: gram.name });
  });

  const dates = await test.step('the server proposes everything but the amount (W05.4, D66)', async () => {
    const daysMeanwhile = [clock.today()];
    await creation.addStock();
    await creation.input('web.booking.amount.amount').fill(String(packs));
    await expect(creation.input('web.lookup.stock.ofPackage', [barcode])).toBeChecked();
    await expect(creation.stock.getByText(t('web.bookings.purchase.stockAmount', [t('web.stock.amountWithSecond',
      [`${numberIn('de', grams)} ${gram.abbreviation}`, inPacks])]), { exact: true })).toBeVisible();
    await creation.expectProposed('web.booking.amount.unit', String(pack.id));
    await creation.expectProposed('web.booking.record.location', String(shelf.id));
    await expect(creation.input('web.lookup.stock.type')).toHaveValue('INVENTORY');
    await creation.expectProposed('web.booking.form.key', String(key.id));
    const purchasedOn = await creation.input('web.bookings.purchase.purchasedOn').inputValue();
    await creation.expectProposed('web.bookings.purchase.purchasedOn', purchasedOn);
    daysMeanwhile.push(clock.today()); // another one only at midnight
    expect(daysMeanwhile).toContain(purchasedOn);
    const dueDate = daysAfter(purchasedOn, DUE_DAYS);
    await creation.expectProposed('web.booking.date.due', dueDate);
    return { purchasedOn, dueDate };
  });

  const { product, confirmation } = await creation.createWithStock(name, subject);
  // It stays while the mouse is on it (W00.8): what was booked is looked at in another tab of the browser.
  await confirmation.hover();
  const productPage = new ProductPage(german, 'de');
  await productPage.expectNumber('stock', 1);
  const beside = new App(await context.newPage(), texts, 'de');
  const besidePage = new ProductPage(beside, 'de');
  const stockTab = new StockPage(beside, 'de', product, gram,
    { isInTab: true, secondOf: (amount) => `${numberIn('de', amount / content)} ${pack.abbreviation}` });
  const journal = new JournalPage(beside, 'de');

  await test.step('the stock tab holds the entry, the journal the booking with its key', async () => {
    await beside.page.goto(`/products/${product.id}?tab=stock`);
    await stockTab.expectEntries([{ amount: grams, location: shelf, ...dates }]);
    await besidePage.show('journal');
    await journal.expectRow('INVENTORY', product, { amount: grams, counted: { amount: packs, unit: pack }, unit: gram,
      location: shelf, key: key.name });
    await journal.expectNumber(1);
  });

  await test.step('"undo" takes the stock back, and the product stays (W00.8, FM-BK-3)', async () => {
    await german.button('web.booking.undo.label', confirmation).click();
    await expect(page.getByText(t('web.booking.undo.done', [t('web.booking.done.initialStock', [subject])])))
      .toBeVisible();
    await expect(german.heading(name)).toBeVisible();
    await productPage.expectNumber('stock', 0);
    await beside.page.goto(`/products/${product.id}?tab=stock`);
    await expect(beside.heading(name)).toBeVisible();
    await stockTab.expectNothing();
    await besidePage.show('journal');
    await journal.expectReversed('INVENTORY', product);
    await journal.expectRow('REVERSAL', product, { amount: -grams, before: grams, unit: gram, location: shelf,
      isReversal: true });
    await journal.expectNumber(2);
  });
});

test('Q-QA-5 W05.4 W00.8 W04.9 FM-P-6 FM-K FM-BK-3 FM-PR-2 D74: a first stock that was bought is a purchase, whose '
  + 'price stands in the price tab until "undo" takes it away from the open tab as well', async ({
  app, clock, context, masterData, page, stock, texts, users,
}) => {
  await users.signedIn(BOOKER);
  const german = app.in('de');
  const { t } = german;
  const [jar, shelf, shop] = await Promise.all([masterData.unit('Jar', 'COUNT'), masterData.location('Shelf'),
    masterData.store('Shop')]);
  const key = await stock.keyFor('PURCHASE', texts.in(INSTALLATION_LANGUAGE)('common.key.PURCHASE_KIND_INITIAL_STOCK'));
  const name = uniqueName('Honey');
  const [jars, price, priceOfOne] = [4, 22, 5.5];
  const subject = t('web.booking.done.row', [`${numberIn('de', jars)} ${jar.abbreviation}`, name]);
  const creation = new ProductCreation(german);

  const purchasedOn = await test.step('book the first stock as a purchase with its price (FM-P-6)', async () => {
    await creation.open();
    await german.field('web.products.name').fill(name);
    await german.field('web.products.amounts.stockUnit').selectOption({ label: jar.name });
    const daysMeanwhile = [clock.today()];
    await creation.addStock();
    await creation.input('web.booking.amount.amount').fill(String(jars));
    await creation.input('web.booking.record.location').selectOption({ label: shelf.name });
    await creation.input('web.booking.record.store').selectOption({ label: shop.name });
    await creation.input('web.bookings.purchase.price', [CURRENCY]).fill(String(price));
    await creation.input('web.lookup.stock.type').selectOption({ label: t('web.lookup.stock.type.purchase') });
    await expect(creation.stock.getByText(t('web.bookings.purchase.stockAmountAndPrice',
      [`${numberIn('de', jars)} ${jar.abbreviation}`, priceIn('de', priceOfOne), jar.abbreviation]), { exact: true }))
      .toBeVisible();
    await creation.expectProposed('web.booking.form.key', String(key.id));
    const day = await creation.input('web.bookings.purchase.purchasedOn').inputValue();
    await creation.expectProposed('web.bookings.purchase.purchasedOn', day);
    daysMeanwhile.push(clock.today()); // another one only at midnight
    expect(daysMeanwhile).toContain(day);
    return day;
  });

  const { product, confirmation } = await creation.createWithStock(name, subject);
  await confirmation.hover();
  // With the keyboard, so that the mouse stays on the confirmation.
  await german.tab('web.products.tab.prices').press('Enter');
  const prices = german.region('web.products.prices.entries');
  const priceRow = german.row(dateIn('de', purchasedOn), prices);
  const figures = german.region('web.products.prices.figures.title', [jar.name]);
  const chart = page.getByRole('img', { name: t('web.products.prices.chart.label', [name, jar.name]), exact: true });

  await test.step('the price tab shows the price with its store, chart and figures (W04.9, FM-PR-2)', async () => {
    await expect(chart).toBeVisible();
    await expect(figures).toBeVisible();
    for (const shown of [shop.name, priceIn('de', price), priceIn('de', priceOfOne)]) {
      await expect(priceRow.getByRole('cell', { name: shown, exact: true })).toBeVisible();
    }
  });

  const beside = new App(await context.newPage(), texts, 'de');
  const journal = new JournalPage(beside, 'de');

  await test.step('the stock tab holds the entry as it was entered, the journal a purchase with key and value',
    async () => {
    await beside.page.goto(`/products/${product.id}?tab=stock`);
    await new StockPage(beside, 'de', product, jar, { isInTab: true, priceOfOne })
      .expectEntries([{ amount: jars, location: shelf, store: shop, purchasedOn }]);
    await beside.page.goto(`/journal?productId=${product.id}`);
    await journal.expectRow('PURCHASE', product,
      { amount: jars, unit: jar, location: shelf, key: key.name, value: price });
    await journal.expectNumber(1);
  });

  await test.step('"undo" takes stock and price away (W00.8, FM-BK-3, FM-PR-2)', async () => {
    await german.button('web.booking.undo.label', confirmation).click();
    await expect(page.getByText(t('web.booking.undo.done', [t('web.booking.done.initialStock', [subject])])))
      .toBeVisible();
    await new ProductPage(german, 'de').expectNumber('stock', 0);
    // Before anything else is pressed: the open tab has read the prices again by itself.
    await expect(page.getByText(t('web.products.prices.none.period'))).toBeVisible();
    await expect(prices.getByText(t('web.list.empty'))).toBeVisible();
    for (const gone of [chart, figures, priceRow]) {
      await expect(gone).toHaveCount(0);
    }
    await german.button('web.products.prices.none.showAll').click();
    await expect(page.getByText(t('web.products.prices.none.ever'))).toBeVisible();
    await expect(priceRow).toHaveCount(0);
    await beside.page.goto(`/journal?productId=${product.id}`);
    await journal.expectReversed('PURCHASE', product);
    await journal.expectRow('REVERSAL', product, { amount: -jars, before: jars, unit: jar, location: shelf,
      value: -price, isReversal: true });
    await journal.expectNumber(2);
  });
});

test('Q-QA-5 W05.4 FM-P-6: who may not book stock is offered none, and creates the product without it', async ({
  administrator, app, masterData, page, t, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_READ', 'JOURNAL_READ'] });
  const [jar, name] = [await masterData.unit('Jar', 'COUNT'), uniqueName('Jam')];
  const creation = new ProductCreation(app);
  await creation.open();
  await app.field('web.products.name').fill(name);
  await app.field('web.products.amounts.stockUnit').selectOption({ label: jar.name });
  await expect(app.region('web.lookup.package.title')).toBeVisible();
  await expect(creation.stock).toHaveCount(0);
  await expect(app.button('web.lookup.stock.add')).toHaveCount(0);
  await expect(page.getByText(t('web.lookup.stock.intro'))).toHaveCount(0);
  const product = await creation.create(name);
  const productPage = new ProductPage(app, 'en');
  await productPage.expectNumber('stock', 0);
  await productPage.expectNumber('journal', 0);
  expect(await administrator.get(`/stock/products/${product.id}`))
    .toMatchObject({ stock: { stockAmount: { amount: 0 } }, stockFigures: { entries: 0 } });
});
