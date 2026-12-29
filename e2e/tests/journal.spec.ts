import { readFile } from 'node:fs/promises';
import { csvRecords } from '../support/csv';
import { dateTimeIn, numberIn, priceIn } from '../support/formats';
import { JournalPage, type ShownBooking } from '../support/journalPage';
import { INSTALLATION_LANGUAGE } from '../support/stack';
import type { Booked } from '../support/stock';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

test('Q-QA-5 W04.6 W21.1 W21.2 W21.4 FM-BK-18: the journal of one product, reached from its page, adds up what went '
  + 'in and out, its export holds the same bookings, and a click on the product leads to it', async ({
  administrator, app, clock, masterData, page, stock, texts, users,
}) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'JOURNAL_READ', 'MASTERDATA_READ'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const cup = await masterData.unit('Cup', 'COUNT');
  const shelf = await masterData.location('Shelf');
  const product = await masterData.product(uniqueName('Yoghurt'), cup);
  const other = await masterData.product(uniqueName('Quark'), cup);
  const [bought, consumed, spoiled, each] = [10, 2.5, 2, 0.5];
  const dueDate = '2099-06-30';
  const buying = { amount: bought, unit: cup, location: shelf, price: bought * each, dueDate };
  const [purchase] = await Promise.all([stock.purchase(product, buying), stock.purchase(other, buying)]);
  const consumption = await stock.consume(product, consumed, cup);
  const reason = texts.in(INSTALLATION_LANGUAGE)('common.key.SPOILAGE_REASON_MOULD');
  const spoilage = await stock.spoil(purchase.entry, spoiled, cup, await stock.keyFor('SPOIL', reason));
  const journal = new JournalPage(german, 'de');

  /** Value and amount of a sum. */
  const sumOf = (sum: number): string[] => [priceIn('de', sum * each), `${numberIn('de', sum)} ${cup.abbreviation}`];
  const nothing = t('web.journal.totals.none');

  /** What the line of a booking says, by what the server answered to it. */
  const lineOf = ({ transaction }: Booked, amount: number, before?: number): ShownBooking => ({
    amount, before, unit: cup, location: shelf, value: amount * each,
    time: dateTimeIn('de', clock.at(new Date(transaction.occurredAt))) });

  await test.step('its page leads to its bookings with their sums (W21.1, W21.2, FM-BK-18)', async () => {
    await page.goto(`/products/${product.id}?tab=journal`);
    await page.getByRole('link', { name: t('web.products.journal.open'), exact: true }).click();
    await expect(page).toHaveURL(`/journal?productId=${product.id}`);
    await journal.expectRow('PURCHASE', product, lineOf(purchase, bought));
    await journal.expectRow('CONSUME', product, lineOf(consumption, -consumed, bought));
    await journal.expectRow('SPOIL', product, lineOf(spoilage, -spoiled, bought - consumed));
    await expect(journal.rows('PURCHASE', other)).toHaveCount(0);
    await journal.expectSums([...sumOf(bought), ...sumOf(consumed), ...sumOf(spoiled), nothing, nothing]);
  });

  await test.step('only what spoiled: list and sums follow the filter (W21.1)', async () => {
    await journal.showOnly('SPOIL');
    await expect(journal.rows('CONSUME', product)).toHaveCount(0);
    await expect(journal.rows('PURCHASE', product)).toHaveCount(0);
    await journal.expectRow('SPOIL', product, lineOf(spoilage, -spoiled, bought - consumed));
    await journal.expectSums([nothing, nothing, ...sumOf(spoiled), nothing, nothing]);
  });

  await test.step('the export holds the booking as the list shows it (FM-BK-18)', async () => {
    const downloading = page.waitForEvent('download');
    await german.button('web.list.export').click();
    const file = await readFile(await (await downloading).path(), 'utf8');
    const column = (key: string): string => t(`server.stockJournal.column.${key}`);
    const { displayName } = await administrator.get<{ displayName: string }>('/me');
    const { occurredAt } = spoilage.transaction;
    const local = clock.at(new Date(occurredAt));
    expect(csvRecords(file, 'de')).toEqual([expect.objectContaining({
      [column('occurredAt')]: `${local.date} ${local.time}`,
      [column('occurredAtUtc')]: occurredAt,
      [column('type')]: t('common.enum.BookingType.SPOIL'),
      [column('key')]: reason,
      [column('product')]: product.name,
      [column('amount')]: numberIn('de', -spoiled),
      [column('amountOld')]: numberIn('de', bought - consumed),
      [column('amountNew')]: numberIn('de', bought - consumed - spoiled),
      [column('unit')]: cup.abbreviation,
      [column('value')]: numberIn('de', -spoiled * each),
      [column('locationFrom')]: shelf.name,
      [column('dueDateOld')]: dueDate,
      [column('dueDateNew')]: dueDate,
      [column('user')]: displayName,
      [column('source')]: t('common.enum.BookingSource.WEB'),
    })]);
  });

  await test.step('a click on the product leads to its page (W21.4)', async () => {
    await journal.rows('SPOIL', product).getByRole('link', { name: product.name, exact: true }).click();
    await expect(german.heading(product.name)).toBeVisible();
    await expect(page).toHaveURL(`/products/${product.id}`);
  });
});
