import type { Locator } from '@playwright/test';
import { BookingDialog } from '../support/booking';
import { dateIn, daysAfter, priceIn } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import { CURRENCY, INSTALLATION_LANGUAGE } from '../support/stack';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

test('Q-QA-5 W19.5 W03 W04.9 W21.3 FM-BK-3 FM-BK-7 FM-PR-2 FM-PR-5: the price of a purchase appears with the product, '
  + 'and a reversal in the journal takes stock and price away', async ({ app, masterData, page, t, texts, users }) => {
  await users.signedIn({
    permissions: ['STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE', 'JOURNAL_READ', 'MASTERDATA_READ'] });
  const [piece, pack] = await Promise.all([masterData.unit('Piece', 'COUNT'), masterData.unit('Pack', 'PACKAGE')]);
  const [store, shelf] = await Promise.all([masterData.store('Dairy'), masterData.location('Shelf')]);
  const dueDays = 400;
  const product = await masterData.product(uniqueName('Butter'), piece, {
    purchaseUnitId: pack.id, defaultLocationId: shelf.id, defaultDueDays: dueDays });
  const piecesPerPack = 10;
  await masterData.conversionOf(product, pack, piecesPerPack, piece);
  const [packs, price] = [2, 6.9];
  const pieces = packs * piecesPerPack;
  const pricePerPiece = 0.345;
  const stockPage = new StockPage(app, 'en', product, piece);
  const journal = new JournalPage(app);
  const prices = app.region('web.products.prices.entries');
  let purchasedOn = '';

  await test.step('buy two packs; location, unit, due date and day are proposed (W19.5)', async () => {
    await page.goto('/stock');
    await app.button('web.stock.book').click();
    const dialog = new BookingDialog(app, 'purchase');
    await dialog.chooseProduct(product);
    await dialog.input('web.booking.amount.amount').fill(String(packs));
    await dialog.input('web.bookings.purchase.price', [CURRENCY]).fill(String(price));
    await dialog.input('web.booking.record.store').selectOption({ label: store.name });

    await expect(dialog.input('web.booking.amount.unit')).toHaveValue(String(pack.id));
    await expect(dialog.input('web.booking.record.location')).toHaveValue(String(shelf.id));
    const day = dialog.root.getByLabel(t('web.bookings.purchase.purchasedOn'), { exact: true });
    await expect(day).not.toHaveValue('');
    purchasedOn = await day.inputValue();
    await expect(dialog.root.getByLabel(t('web.booking.date.due'), { exact: true }))
      .toHaveValue(daysAfter(purchasedOn, dueDays));
    const bought = `${packs} ${pack.abbreviation}`;
    const intoStock = t('web.booking.stock.withSecond', [stockPage.amount(pieces), bought]);
    await expect(dialog.root.getByText(t('web.bookings.purchase.stockAmountAndPrice',
      [intoStock, priceIn('en', pricePerPiece), piece.abbreviation]))).toBeVisible();
    await dialog.book(t('web.booking.done.row', [bought, product.name]));
  });

  const entry = { amount: pieces, location: shelf, purchasedOn, store, dueDate: daysAfter(purchasedOn, dueDays) };

  await test.step('the stock page shows the entry (W03)', async () => {
    await stockPage.open();
    await stockPage.expectEntries([entry]);
  });

  async function openPrices(): Promise<void> {
    await page.goto(`/products/${product.id}?tab=prices`);
    await expect(app.tab('web.products.tab.prices')).toHaveAttribute('aria-selected', 'true');
  }
  const priceRow = (): Locator => app.row(dateIn('en', purchasedOn), prices);
  const figures = app.region('web.products.prices.figures.title', [piece.name]);

  await test.step('the price tab shows the price with its store and source (FM-PR-2, W04.9)', async () => {
    await openPrices();
    for (const shown of [store.name, priceIn('en', price), priceIn('en', pricePerPiece),
      t('common.enum.PriceSource.PURCHASE')]) {
      await expect(priceRow().getByRole('cell', { name: shown, exact: true })).toBeVisible();
    }
    const last = priceIn('en', pricePerPiece);
    await expect(figures.getByRole('definition')).toContainText([last, last, last, last]);
  });

  await test.step('reverse the purchase in the journal (W21.3, FM-BK-3)', async () => {
    await page.goto(`/journal?productId=${product.id}`);
    const purchase = journal.rows('PURCHASE', product);
    await expect(purchase).toHaveCount(1);
    await purchase.getByRole('button', { name: t('web.journal.reversal.action') }).click();
    const dialog = app.dialog('web.journal.reversal.title');
    const reason = texts.in(INSTALLATION_LANGUAGE)('common.key.REVERSAL_REASON_WRONG_ENTRY');
    await app.field('web.journal.reversal.reason', dialog).selectOption({ label: reason });
    await app.button('web.journal.reversal.action', dialog).click();
    await expect(dialog).toBeHidden();

    await expect(purchase.getByText(t('web.journal.reversed'), { exact: true })).toBeVisible();
    const reversal = journal.rows('REVERSAL', product);
    await expect(reversal).toHaveCount(1);
    await expect(reversal.getByText(reason, { exact: true })).toBeVisible();
    await expect(reversal.getByRole('link', { name: t('web.journal.reverses'), exact: true })).toBeVisible();
  });

  await test.step('neither the entry nor its price is left (FM-PR-5)', async () => {
    await openPrices();
    await app.button('web.products.prices.none.showAll').click();
    await expect(page.getByText(t('web.products.prices.none.ever'))).toBeVisible();
    await expect(priceRow()).toHaveCount(0);
    await app.navigationLink('web.nav.stock').click();
    await stockPage.search();
    await stockPage.expectNothing();
  });
});
