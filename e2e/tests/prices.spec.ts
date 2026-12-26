import type { Locator } from '@playwright/test';
import { dateIn, priceIn } from '../support/formats';
import type { NamedRecord } from '../support/masterData';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const DAY_IN_MILLISECONDS = 86_400_000;
const ISO_DATE_LENGTH = 10;

/** `YYYY-MM-DD`; from two days on in the past in every time zone. */
function daysAgo(days: number): string {
  return new Date(Date.now() - days * DAY_IN_MILLISECONDS).toISOString().slice(0, ISO_DATE_LENGTH);
}

test('Q-QA-5 W04.9 FM-PR-4 FM-PR-6: prices of two stores give key figures, and an outlier no longer counts', async ({
  app, masterData, page, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const pack = await masterData.unit('Pack', 'PACKAGE');
  const [shop, market] = await Promise.all([masterData.store('Corner shop'), masterData.store('Market')]);
  const product = await masterData.product(uniqueName('Butter'), pack);
  const cheap = { store: shop, price: 1.6, date: daysAgo(20) };
  const dear = { store: market, price: 2.4, date: daysAgo(5) };
  const table = german.region('web.products.prices.entries');
  const figures = german.region('web.products.prices.figures.title', [pack.name]);
  const rowOf = (store: NamedRecord): Locator => table.getByRole('row')
    .filter({ has: page.getByRole('cell', { name: store.name, exact: true }) });

  async function record({ store, price, date }: typeof cheap): Promise<void> {
    await german.button('web.products.prices.add').click();
    const dialog = german.dialog('web.products.prices.newTitle', [product.name]);
    await german.field('web.products.prices.date', dialog).fill(date);
    await german.field('web.products.prices.store', dialog).selectOption({ label: store.name });
    await german.field('web.products.prices.packPrice', dialog).fill(String(price).replace('.', ','));
    await german.button('web.form.save', dialog).click();
    await expect(dialog).toBeHidden();
    await expect(german.row(dateIn('de', date), table).getByRole('cell', { name: priceIn('de', price), exact: true }))
      .toHaveCount(2); // the price of the package and per package
  }

  /** Every key figure, in the order of the page. */
  async function expectFigures(values: {
    last: number; lowest: number; highest: number; mean: number; change: string; count: number;
  }): Promise<void> {
    await expect(figures.getByRole('term')).toHaveText([t('web.products.prices.figures.last'),
      t('web.products.prices.figures.lowest'), t('web.products.prices.figures.highest'),
      t('web.products.prices.figures.mean'),
      t('web.products.prices.figures.change'), t('web.products.prices.figures.count')]);
    await expect(figures.getByRole('definition')).toHaveText([priceIn('de', values.last), priceIn('de', values.lowest),
      priceIn('de', values.highest), priceIn('de', values.mean), values.change,
      t('web.products.prices.figures.countOf', [values.count, 2])]);
  }

  await test.step('record two prices (FM-PR-3)', async () => {
    await page.goto(`/products/${product.id}?tab=prices`);
    await record(cheap);
    await record(dear);
    const rise = t('web.products.prices.figures.more', [priceIn('de', 0.8)]);
    const percent = t('web.products.prices.figures.more', [t('web.products.prices.figures.percent', [50])]);
    await expectFigures({ last: 2.4, lowest: 1.6, highest: 2.4, mean: 2,
      change: t('web.products.prices.figures.changeBoth', [rise, percent]), count: 2 });
  });

  await test.step('exclude the dear one (FM-PR-4)', async () => {
    const yes = t('web.list.yes');
    await expect(rowOf(market).getByRole('cell', { name: yes, exact: true })).toHaveCount(0);
    await german.chooseRowAction(
      t('web.products.prices.entryName', [dateIn('de', dear.date), market.name, priceIn('de', dear.price)]),
      'web.products.prices.exclude', table);
    await expect(rowOf(market).getByRole('cell', { name: yes, exact: true })).toHaveCount(1);
    await expect(rowOf(shop).getByRole('cell', { name: yes, exact: true })).toHaveCount(0);
    await expectFigures({ last: 1.6, lowest: 1.6, highest: 1.6, mean: 1.6,
      change: t('web.products.prices.figures.changeBoth',
        [priceIn('de', 0), t('web.products.prices.figures.percent', [0])]), count: 1 });
  });
});
