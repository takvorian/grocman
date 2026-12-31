import { PIECES_PER_CRATE, UNREADABLE_AMOUNT } from '../grocy/household';
import type { Api } from '../support/api';
import { leaveTimeForImports, withImportsAlone } from '../support/exclusive';
import { numberIn } from '../support/formats';
import { GROCY_KEY } from '../support/grocy';
import { Household, named, ownRecords, type Situation } from '../support/household';
import { importedStock } from '../support/importedStock';
import { ImportPage } from '../support/importPage';
import { JournalPage } from '../support/journalPage';
import type { NamedRecord, Unit } from '../support/masterData';
import { beginningWith } from '../support/patterns';
import { ProductPage } from '../support/productPage';
import { INSTALLATION_LANGUAGE } from '../support/stack';
import { StockPage, type ShownEntry } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 180_000;
const CONSUMED = 2;
const PURCHASED_ON = '2026-05-04';
const CELLAR = 5;

test.beforeEach(() => { leaveTimeForImports(OWN_TIME_MILLISECONDS); });

/** Every booking an import has ever made. */
async function bookings(api: Api): Promise<number[]> {
  const rows = await api.getAll<{ transactionId: number }>('/stock-transactions', { source: 'IMPORT_STOCK' });
  return [...new Set(rows.map(({ transactionId }) => transactionId))].toSorted((one, other) => one - other);
}

/** D86 (a): everything an import does with the stock is one booking. */
async function expectOneMore(api: Api, before: readonly number[]): Promise<void> {
  expect((await bookings(api)).filter((id) => !before.includes(id)), 'the bookings of one import').toHaveLength(1);
}

test('Q-QA-5 FM-IMP-3 FM-IMP-5 D86 W03.2 W04.1 W21.2 W21.3 W26.4: the stock comes from Grocy once, follows its '
  + 'changes, and what was booked on in GrocMan stays', async ({
  administrator, app, grocy, page, stock, t, texts, users,
}) => {
  await users.signedIn({ permissions: ['SETTINGS_ADMIN', 'MASTERDATA_READ', 'STOCK_READ', 'STOCK_BOOK',
    'STOCK_REVERSE', 'JOURNAL_READ'] });
  const mark = uniqueMark();
  const [first, later] = [Household.of(mark), Household.of(mark, 'later')];
  const own = ownRecords(mark);
  const { followed, drawn, kept, unreadable, missing, added } = own.stock;
  const initialStock = texts.in(INSTALLATION_LANGUAGE)('common.key.INVENTORY_REASON_INITIAL_STOCK');

  async function situation(): Promise<Situation> {
    return { behaviour: 'UPDATE', scopes: ['MASTER_DATA', 'STOCK'], ...await grocy.before() };
  }

  await withImportsAlone(async () => {
    // Some of the recorded stock is due soon or was long ago: all of it belongs to this test until it is used up.
    await grocy.settledAfter(first, async () => {
      const importPage = await ImportPage.open(app, grocy);

      await test.step('the import brings every entry as Grocy has it (FM-IMP-3)', async () => {
        await importPage.connect(first.address, GROCY_KEY);
        await importPage.choose('UPDATE', ['MASTER_DATA', 'STOCK']);
        const now = await situation();
        await importPage.readPreview(first, now);
        const before = await bookings(administrator);
        await importPage.start(first, now);
        await expectOneMore(administrator, before);
        await first.expectStock(administrator);
      });

      const piece = await named<Unit>(administrator, '/units', first.product(own.steady.id).stockUnit);
      const [larder, cellar] = [await named(administrator, '/locations', own.location.name),
        await named(administrator, '/locations', first.nameOf('locations', CELLAR))];
      const store = await named(administrator, '/stores', own.store.name);
      const steady = await named(administrator, '/products', own.steady.name);
      const placed = { location: larder, purchasedOn: PURCHASED_ON };
      const opened = { ...placed, amount: drawn.amount, opened: true, dueDate: '2031-04-30', priceOfOne: 0.75 };
      const closed = { ...placed, amount: followed.amount, store, dueDate: '2031-05-31', priceOfOne: 0.5 };
      const secondOf = (amount: number): string => `${numberIn('en', amount / PIECES_PER_CRATE)} ${own.unit.name}`;
      const stockPage = new StockPage(app, 'en', steady, piece, { secondOf });
      const productPage = new ProductPage(app, 'en');

      await test.step('the stock page and the tab of the product show them (W03.2, W04.1)', async () => {
        await stockPage.open();
        await stockPage.expectEntries([opened, closed]);
        await productPage.open(steady);
        await productPage.show('stock');
        await productPage.expectNumber('stock', 2);
        await new StockPage(app, 'en', steady, piece, { secondOf, isInTab: true }).expectEntries([opened, closed]);
      });

      await test.step('another import of the same finds nothing to book', async () => {
        const before = await bookings(administrator);
        const { run } = await grocy.import(first, await situation());
        expect(run.stages.flatMap(({ counts }) => counts).filter(({ created, updated }) => created + updated > 0))
          .toEqual([]);
        expect(await bookings(administrator)).toEqual(before);
        await first.expectStock(administrator);
      });

      await test.step('the journal has the import, which cannot be reversed (W21.2, W21.3, D86)', async () => {
        // Before anything is taken from what was imported: a booking with later ones about its entries has no button
        // either. The purchase makes an entry of its own.
        const { entry } = await stock.purchase(steady, { amount: 1, unit: piece, location: larder,
          dueDate: '2031-12-31' });
        await page.goto(`/journal?productId=${steady.id}`);
        const journal = new JournalPage(app, 'en');
        await journal.expectRows('INVENTORY', steady, [
          { amount: drawn.amount, unit: piece, location: larder, key: initialStock,
            value: drawn.amount * opened.priceOfOne },
          { amount: followed.amount, unit: piece, location: larder, key: initialStock,
            value: followed.amount * closed.priceOfOne }]);
        // The name of the button goes on with that of the line.
        const reverse = { name: beginningWith(t('web.journal.reversal.action')) };
        // The purchase can be, by the same user in the same list.
        await expect(journal.rows('PURCHASE', steady).getByRole('button', reverse)).toBeVisible();
        await expect(journal.rows('INVENTORY', steady).getByRole('button', reverse)).toHaveCount(0);
        await stock.useUp(entry);
      });

      const renamed = await named(administrator, '/products', own.renamed.name);
      await stock.consume(steady, CONSUMED, piece);
      await stock.consume(renamed, CONSUMED, piece);

      await test.step('after changes on both sides it follows Grocy where nobody has booked (D86)', async () => {
        const again = await ImportPage.open(app, grocy);
        await again.connect(later.address, GROCY_KEY);
        await again.choose('UPDATE', ['MASTER_DATA', 'STOCK']);
        const before = await situation();
        const now: Situation = { ...before, changed: [own.renamed.laterName], stock: { ...before.stock, drawn: {
          [drawn.id]: { left: drawn.amount - CONSUMED, imported: drawn.amount },
          [kept.id]: { left: kept.amount - CONSUMED, imported: kept.amount } } } };
        await again.readPreview(later, now);
        const booked = await bookings(administrator);
        const { id } = await again.start(later, now);
        await expectOneMore(administrator, booked);
        await later.expectStock(administrator, [drawn, kept, unreadable, missing].map((entry) => entry.id));
        await expectSaid(id);
      });

      /** The log of the run names each entry it has left as it is, and why (FM-IMP-5). */
      async function expectSaid(id: number): Promise<void> {
        await page.goto(`/settings/system/imports/${id}`);
        const messages = app.region('web.import.messages.title');
        const unit = piece.name;
        for (const [entity, product, text] of [
          ['STOCK_ENTRY', steady.name, t('server.import.message.STOCK_KEPT_CHANGED',
            [drawn.amount - CONSUMED, unit, drawn.later.amount, unit])],
          ['STOCK_ENTRY', own.renamed.laterName, t('server.import.message.STOCK_KEPT',
            [kept.amount - CONSUMED, unit, kept.amount, unit])],
          ['STOCK_ENTRY', own.known.name, t('server.import.message.STOCK_AMOUNT_NOT_READABLE', [UNREADABLE_AMOUNT])],
          ['PRODUCT', own.known.name, t('server.import.message.STOCK_KEPT_UNSURE', [1])]] as const) {
          await app.field('web.import.count.entity', messages)
            .selectOption({ label: t(`common.enum.ImportEntity.${entity}`) });
          await expect(messages.getByRole('row').filter({ hasText: product })
            .getByRole('cell', { name: text, exact: true })).toHaveCount(1);
        }
      }

      await test.step('the stock page shows what stayed and what followed (W03.2)', async () => {
        await stockPage.open();
        await stockPage.expectEntries([{ ...opened, amount: drawn.amount - CONSUMED },
          { ...closed, amount: followed.later.amount, location: cellar, dueDate: followed.later.due }]);
        const showOf = async (product: NamedRecord, entries: readonly ShownEntry[]): Promise<void> => {
          const its = new StockPage(app, 'en', product, piece, { secondOf });
          await its.open();
          await its.expectEntries(entries);
        };
        // One of them is gone from Grocy; the amount of the other one cannot be read, so it may be the same stock.
        const known = await named(administrator, '/products', own.known.name);
        await showOf(known, [
          { ...placed, amount: unreadable.amount, dueDate: '2031-02-28' },
          { ...placed, amount: missing.amount, dueDate: '2031-08-31' }]);
        await showOf({ ...renamed, name: own.renamed.laterName }, [
          { ...placed, amount: kept.amount - CONSUMED, dueDate: '2031-03-31' }]);
        const pickled = await named(administrator, '/products', own.added.name);
        await showOf(pickled, [
          { ...placed, amount: added.amount, dueDate: '2031-01-31', priceOfOne: 0.25 }]);
      });
    });

    // The last import of the household found nothing in stock any more.
    expect(await importedStock(administrator)).toEqual(new Map());
  });
});
