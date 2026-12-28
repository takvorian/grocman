import { readFile } from 'node:fs/promises';
import { csvRecords } from '../support/csv';
import { numberIn, priceIn } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import { INSTALLATION_LANGUAGE } from '../support/stack';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

test('Q-QA-5 W21.1 W21.4 FM-BK-18: the journal of one product, reached by its address, adds up what went in and out, '
  + 'and its export holds the same bookings', async ({ app, masterData, page, stock, texts, users }) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'JOURNAL_READ'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const cup = await masterData.unit('Cup', 'COUNT');
  const shelf = await masterData.location('Shelf');
  const product = await masterData.product(uniqueName('Yoghurt'), cup);
  const other = await masterData.product(uniqueName('Quark'), cup);
  const [bought, consumed, spoiled, each] = [10, 2.5, 2, 0.5];
  const buying = { amount: bought, unit: cup, location: shelf, price: bought * each };
  const [purchase] = await Promise.all([stock.purchase(product, buying), stock.purchase(other, buying)]);
  await stock.consume(product, consumed, cup);
  const reason = texts.in(INSTALLATION_LANGUAGE)('common.key.SPOILAGE_REASON_MOULD');
  await stock.spoil(purchase, spoiled, cup, await stock.keyFor('SPOIL', reason));
  const journal = new JournalPage(german);
  const amountOf = (value: number): string => `${numberIn('de', value)} ${cup.abbreviation}`;

  /** Value and amount of a sum. */
  const sumOf = (sum: number): string[] => [priceIn('de', sum * each), amountOf(sum)];

  await test.step('the address names the product; the sums are those of its bookings (W21.1, FM-BK-18)', async () => {
    await page.goto(`/journal?productId=${product.id}`);
    for (const type of ['PURCHASE', 'CONSUME', 'SPOIL'] as const) {
      await expect(journal.rows(type, product)).toHaveCount(1);
    }
    await expect(journal.rows('PURCHASE', other)).toHaveCount(0);
    await expect(journal.rows('CONSUME', product).getByRole('cell', { name: amountOf(-consumed) })).toBeVisible();
    await journal.expectSums({ receipts: sumOf(bought), consumption: sumOf(consumed), spoilage: sumOf(spoiled) });
  });

  await test.step('only what spoiled: list and sums follow the filter (W21.1)', async () => {
    await page.goto(`/journal?productId=${product.id}&type=SPOIL`);
    await expect(journal.rows('SPOIL', product)).toHaveCount(1);
    await expect(journal.rows('CONSUME', product)).toHaveCount(0);
    await journal.expectSums({ spoilage: sumOf(spoiled) });
  });

  await test.step('the export holds the booking as the list shows it (W21.4)', async () => {
    const downloading = page.waitForEvent('download');
    await german.button('web.list.export').click();
    const file = await readFile(await (await downloading).path(), 'utf8');
    const column = (key: string): string => t(`server.stockJournal.column.${key}`);
    expect(csvRecords(file, 'de')).toEqual([expect.objectContaining({
      [column('type')]: t('common.enum.BookingType.SPOIL'),
      [column('key')]: reason,
      [column('product')]: product.name,
      [column('amount')]: numberIn('de', -spoiled),
      [column('amountOld')]: numberIn('de', bought - consumed),
      [column('amountNew')]: numberIn('de', bought - consumed - spoiled),
      [column('unit')]: cup.abbreviation,
      [column('locationFrom')]: shelf.name,
    })]);
  });
});
