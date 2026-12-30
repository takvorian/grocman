import { Api } from '../support/api';
import { BookingDialog } from '../support/booking';
import { daysAgo } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import type { Unit } from '../support/masterData';
import { type Figures, ProductPage } from '../support/productPage';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const DUE = '2099-05-31';
const EACH = 1.5;

test('Q-QA-5 W04.1 W04.2 W04.6 W19.2 W21.2 FM-U-5 FM-BK-8 D73 D79: the page of a product shows its key figures, stock '
  + 'and journal as the server has them, and a consumption booked there changes all three at once', async ({
  administrator, app, masterData, page, stock, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'STOCK_READ', 'STOCK_BOOK', 'JOURNAL_READ'],
    language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const [bottle, crate] = await Promise.all([masterData.unit('Bottle', 'COUNT'), masterData.unit('Crate', 'PACKAGE')]);
  const [cellar, shop] = await Promise.all([masterData.location('Cellar'), masterData.store('Shop')]);
  const [product, other] = await Promise.all([masterData.product(uniqueName('Juice'), bottle),
    masterData.product(uniqueName('Cider'), bottle)]);
  await masterData.conversionOf(product, crate, 6, bottle);
  const opened = { amount: 5, location: cellar, store: shop, purchasedOn: daysAgo(20), dueDate: DUE, opened: true };
  const closed = { amount: 8, location: cellar, store: shop, purchasedOn: daysAgo(10), dueDate: DUE };
  /** A present: it counts with the last price of the product (FM-S-5). */
  const unpriced = { amount: 3, location: cellar, purchasedOn: daysAgo(15), dueDate: DUE };
  await stock.purchase(product, { ...unpriced, unit: bottle });
  for (const { amount, ...entry } of [opened, closed]) {
    await stock.purchase(product, { ...entry, amount, unit: bottle, price: amount * EACH });
  }
  await stock.purchase(other, { ...closed, unit: bottle, price: EACH });
  const productPage = new ProductPage(german, 'de');
  const stockTab = new StockPage(german, 'de', product, bottle, { priceOfOne: EACH, isInTab: true });
  const journalTab = new JournalPage(german, 'de');
  const figures = (): Promise<Figures> => administrator.get(`/stock/products/${product.id}`);

  await test.step('key figures and numbers of the tabs are those of the server (W04.1, W04.2)', async () => {
    await page.goto(`/products/${product.id}`);
    await productPage.expectNumber('stock', 3);
    await productPage.expectNumber('journal', 3);
    const read = await figures();
    expect(read.stockFigures).toMatchObject({ openedAmount: { amount: opened.amount }, entriesAtLastPrice: 1 });
    await productPage.expectFigures(read);
  });

  await test.step('the key figures lead to the stock tab: the entries of the product and no other', async () => {
    await productPage.followFigure('toStock');
    await productPage.expectShown('stock');
    await stockTab.expectEntries([opened, unpriced, closed]);
  });

  /** All there is of the opened entry, which is used first (FM-S-4). */
  const consumed = opened.amount;

  await test.step('consume from the tab: the dialog knows the product and offers the units of the server', async () => {
    await german.button('web.booking.consumption').click();
    const dialog = new BookingDialog(german, 'consumption');
    await expect(dialog.root.getByText(product.name, { exact: true })).toBeVisible();
    const units = await administrator.get<Unit[]>(`/products/${product.id}/units`);
    expect(units.map(({ id }) => id)).toEqual(expect.arrayContaining([bottle.id, crate.id]));
    await expect(dialog.input('web.booking.amount.unit').getByRole('option'))
      .toHaveText(units.map(({ name, abbreviation }) => t('web.booking.amount.unitOption', [name, abbreviation])));
    await dialog.input('web.booking.amount.unit')
      .selectOption({ label: t('web.booking.amount.unitOption', [bottle.name, bottle.abbreviation]) });
    await dialog.input('web.booking.amount.amount').fill(String(consumed));
    await dialog.book(stockTab.subject(consumed));
  });

  await test.step('list, numbers and key figures follow without a reload', async () => {
    await stockTab.expectEntries([unpriced, closed]);
    await productPage.expectNumber('stock', 2);
    await productPage.expectNumber('journal', 4);
    await productPage.show('data');
    const now = await figures();
    expect(now.usage.consumption.amount.amount).toBe(consumed);
    expect(now.stockFigures.openedAmount.amount).toBe(0);
    await productPage.expectFigures(now);
  });

  const shown = { unit: bottle, location: cellar };

  await test.step('the key figures lead to the booking of the last purchase, and to no other', async () => {
    const { lastPurchase } = await figures();
    await productPage.followFigure('last.booking');
    await expect(page).toHaveURL(`/journal?transactionId=${lastPurchase.transactionId}`);
    await expect(page.getByText(t('web.journal.one.shown'))).toBeVisible();
    await journalTab.expectRow('PURCHASE', product,
      { ...shown, amount: closed.amount, value: closed.amount * EACH });
    await journalTab.expectNumber(1);
    await page.goBack();
  });

  await test.step('the journal tab holds the bookings of this product alone, and leads to the journal', async () => {
    await productPage.show('journal');
    await journalTab.expectRows('PURCHASE', product, [{ ...shown, amount: unpriced.amount },
      ...[opened, closed].map(({ amount }) => ({ ...shown, amount, value: amount * EACH }))]);
    await journalTab.expectRow('CONSUME', product,
      { ...shown, amount: -consumed, before: opened.amount, value: -consumed * EACH });
    await journalTab.expectNumber(4);
    await page.getByRole('link', { name: t('web.products.journal.open'), exact: true }).click();
    await expect(page).toHaveURL(`/journal?productId=${product.id}`);
    await journalTab.expectNumber(4);
  });
});

test('Q-QA-5 W04.1 D63: without the right to read master data the page of a product stays closed, and its key figures '
  + 'come without the average price', async ({ administrator, app, masterData, page, stock, users }) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK', 'JOURNAL_READ'] });
  const bottle = await masterData.unit('Bottle', 'COUNT');
  const product = await masterData.product(uniqueName('Syrup'), bottle);
  await stock.purchase(product,
    { amount: 2, unit: bottle, location: await masterData.location('Cellar'), price: 2 * EACH });
  await page.goto(`/products/${product.id}?tab=stock`);
  await expect(app.heading(app.t('web.noAccess.title'))).toBeVisible();
  await expect(page.getByRole('tab')).toHaveCount(0);
  const path = `/stock/products/${product.id}`;
  expect(await administrator.get(path)).toHaveProperty('averagePrice.price', EACH);
  const answered = await new Api(page.request).get(path);
  expect(answered).toHaveProperty('stock.stockAmount.amount', 2);
  expect(answered).not.toHaveProperty('averagePrice');
});

for (const { reason, change, consumption, title } of [
  { reason: 'inactive', change: { active: false }, consumption: 1, title: 'takes no new stock, and what is left of an '
    + 'inactive product can still be consumed' },
  { reason: 'notTracked', change: { stockTracked: false }, consumption: 0, title: 'books nothing for a '
    + 'product as a whole whose stock is not tracked any more, and what is left is consumed entry by entry' },
]) {
  test(`Q-QA-5 W04.1 FM-P-3 FM-P-8 D79: the stock tab ${title}, and says why`, async ({
    app, masterData, page, stock, users,
  }) => {
    await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_READ', 'STOCK_BOOK'] });
    const bag = await masterData.unit('Bag', 'COUNT');
    const product = await masterData.product(uniqueName('Salt'), bag);
    const left = { amount: 3, location: await masterData.location('Pantry'), purchasedOn: daysAgo(10) };
    await stock.purchase(product, { ...left, unit: bag });
    await masterData.change(product, change);
    await page.goto(`/products/${product.id}?tab=stock`);
    const stockTab = new StockPage(app, 'en', product, bag, { isInTab: true });
    await stockTab.expectEntries([left]);
    await new ProductPage(app, 'en').expectNumber('stock', 1);
    const why = `web.products.stock.${reason}`;
    await expect(page.getByText(`${app.t(why)} ${app.t(`${why}.remedy`)}`, { exact: true })).toBeVisible();
    await expect(app.button('web.stock.book')).toHaveCount(0);
    await expect(app.button('web.booking.consumption')).toHaveCount(consumption);
    await expect(app.button('web.list.rowButton', page, [app.t('web.booking.consumption'), stockTab.nameOf(left)]))
      .toBeVisible();
  });
}
