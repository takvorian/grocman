import { App } from '../support/app';
import { EntryTable } from '../support/entryTable';
import { dateIn, daysAfter } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import { INSTALLATION_LANGUAGE } from '../support/stack';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const PURCHASED_ON = '2026-01-05';
/** Far enough away that no entry of these tests is ever reported as expiring. */
const [SOONER, CORRECTED, LATER] = ['2098-03-01', '2098-04-15', '2099-05-31'];

interface Transaction {
  transactionId: number;
  type: string;
  reversesTransactionId?: number;
}

test('Q-QA-5 W06.6 W00.8 W03.2 W21.2 FM-BK-3 FM-BK-11 FM-BK-16 D76 D78: one save of the table moves an entry, sets the '
  + 'due date of another right and notes something, as two bookings that "undo" takes back; the note stays', async ({
  administrator, app, context, masterData, page, stock, texts, users,
}) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE', 'JOURNAL_READ'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const jar = await masterData.unit('Jar', 'COUNT');
  const [pantry, cellar] = await Promise.all([masterData.location('Pantry'), masterData.location('Cellar')]);
  const [product, other] = await Promise.all([masterData.product(uniqueName('Pickles'), jar),
    masterData.product(uniqueName('Olives'), jar)]);
  const bought = { unit: jar, location: pantry, purchasedOn: PURCHASED_ON };
  const placed = { location: pantry, purchasedOn: PURCHASED_ON };
  const wrong = { ...placed, amount: 10, dueDate: SOONER };
  const toMove = { ...placed, amount: 6, dueDate: LATER };
  const toNote = { ...placed, amount: 3 };
  await stock.purchase(product, { ...bought, amount: wrong.amount, dueDate: SOONER });
  await stock.purchase(product, { ...bought, amount: toMove.amount, dueDate: LATER });
  const noted = await stock.purchase(product, { ...bought, amount: toNote.amount });
  await stock.purchase(other, { ...bought, location: cellar, amount: 1 });
  const before = [wrong, toMove, toNote];
  const stockPage = new StockPage(german, 'de', product, jar);
  const table = new EntryTable(german, 'de', stockPage);
  const note = uniqueName('Lid is loose');
  const reason = texts.in(INSTALLATION_LANGUAGE)('common.key.INVENTORY_REASON_COUNT_CORRECTION');
  const transactions = (): Promise<Transaction[]> =>
    administrator.getAll('/stock-transactions', { productId: product.id, sort: 'createdAt,asc' });

  await test.step('the table shows what the stock page was narrowed to, and tells the entries apart', async () => {
    await page.goto('/');
    await stockPage.open();
    await stockPage.filterByLocation(pantry);
    await stockPage.expectEntries(before);
    await table.open();
    await table.expectEntries(before);
  });

  const confirmation = await test.step('nothing is booked before the view has shown what will be (D78)', async () => {
    await table.edit(toMove, 'location', cellar.name);
    await table.edit(wrong, 'dueDate', dateIn('de', CORRECTED));
    await table.edit(toNote, 'note', note);
    await table.expectChanges(3, 3);
    const view = await table.review();
    await view.expectPlanned(toMove, 'transfer', [t('web.booking.change.move', [pantry.name, cellar.name])]);
    await view.expectPlanned(wrong, 'correction',
      [t('web.booking.change.due', [dateIn('de', SOONER), dateIn('de', CORRECTED)])]);
    await view.expectPlanned(toNote, 'none',
      [t('web.stockEntries.save.note', [t('web.booking.change.noDate'), note])]);
    await expect(view.entries).toHaveCount(3);
    for (const counted of ['moved', 'corrected', 'unbooked']) {
      await expect(view.root.getByText(t(`web.stockEntries.save.${counted}`, [1]), { exact: true })).toBeVisible();
    }
    expect((await transactions()).map(({ type }) => type)).toEqual(['PURCHASE', 'PURCHASE', 'PURCHASE']);
    expect(await stock.stored(noted.entry)).not.toHaveProperty('note');
    await german.field('web.stockEntries.save.correctionKey', view.root)
      .selectOption({ label: reason });
    return await view.book([t('web.booking.done.transfer', [stockPage.subject(toMove.amount)]),
      t('web.booking.done.entries', [stockPage.subject(wrong.amount)])].join(' · '));
  });

  // It stays while the mouse is on it (W00.8): what was booked is looked at in another tab of the browser.
  await confirmation.hover();
  const beside = new App(await context.newPage(), texts, 'de');
  const stockBeside = new StockPage(beside, 'de', product, jar);
  const tableBeside = new EntryTable(beside, 'de', stockBeside);
  const journal = new JournalPage(beside, 'de');

  const booked = await test.step('the stock page shows the entries as saved, the journal both bookings', async () => {
    await stockBeside.openByAddress();
    await stockBeside.expectEntries([{ ...wrong, dueDate: CORRECTED }, { ...toMove, location: cellar }, toNote]);
    await stockBeside.open();
    await stockBeside.filterByLocation(pantry);
    await tableBeside.open();
    await tableBeside.expectEntries([{ ...wrong, dueDate: CORRECTED }, toNote]);
    await expect(await tableBeside.cell(toNote, 'note')).toHaveText(note);
    await beside.page.goto(`/journal?productId=${product.id}`);
    await journal.expectRow('TRANSFER', product,
      { amount: toMove.amount, unit: jar, location: pantry, movedTo: cellar });
    await journal.expectRow('INVENTORY', product,
      { amount: wrong.amount, unit: jar, location: pantry, dueDates: [SOONER, CORRECTED], key: reason });
    const [transfer, correction, ...others] = (await transactions()).filter(({ type }) => type !== 'PURCHASE');
    expect([transfer?.type, correction?.type, others.length]).toEqual(['TRANSFER', 'INVENTORY', 0]);
    return { transfer: transfer?.transactionId, correction: correction?.transactionId };
  });

  await test.step('"undo" takes back both, the last one first; the note stays, as the page says (D76)', async () => {
    await expect(confirmation.getByText(t('web.booking.undo.detailsStay'), { exact: true })).toBeVisible();
    await german.button('web.booking.undo.label', confirmation).click();
    await expect(confirmation).toContainText(t('web.booking.undo.done', ['']).trim());
    await expect(confirmation.getByText(t('web.booking.undo.detailsStay'), { exact: true })).toBeVisible();
    const reversals = (await transactions()).filter(({ type }) => type === 'REVERSAL');
    expect(reversals.map(({ reversesTransactionId }) => reversesTransactionId))
      .toEqual([booked.correction, booked.transfer]);
    await beside.page.goto(`/journal?productId=${product.id}`);
    await journal.expectReversed('TRANSFER', product);
    await journal.expectReversed('INVENTORY', product);
    await journal.expectRows('REVERSAL', product, [
      { amount: toMove.amount, unit: jar, location: cellar, movedTo: pantry, isReversal: true },
      { amount: wrong.amount, unit: jar, location: pantry, dueDates: [CORRECTED, SOONER], isReversal: true }]);
    await stockBeside.openByAddress();
    await stockBeside.expectEntries(before);
    await table.expectEntries(before);
    await expect(await table.cell(toNote, 'note')).toHaveText(note);
  });
});

test('Q-QA-5 W06.6 W03.2 FM-BK-11 FM-BK-12 D78: what is not meant for freezing gets into a freezer from the table only '
  + 'when confirmed, and has the due date afterwards that the view has shown', async ({
  app, clock, masterData, page, stock, t, users,
}) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK'] });
  const box = await masterData.unit('Box', 'COUNT');
  const [counter, freezer] = await Promise.all([masterData.location('Counter'),
    masterData.location('Freezer', 'FREEZER')]);
  const dueDaysAfterFreezing = 1000;
  const product = await masterData.product(uniqueName('Lettuce'), box, { freezable: false, dueDaysAfterFreezing });
  const entry = { amount: 4, location: counter, purchasedOn: PURCHASED_ON, dueDate: SOONER };
  const bought = await stock.purchase(product, { ...entry, unit: box });
  const stockPage = new StockPage(app, 'en', product, box);
  const table = new EntryTable(app, 'en', stockPage);
  await page.goto('/');
  await stockPage.open();
  await stockPage.filterByLocation(counter);
  await table.open();
  await table.expectEntries([entry]);
  await table.edit(entry, 'location', freezer.name);
  const daysMeanwhile = [clock.today()];
  const view = await table.review();

  await test.step('without the confirmation nothing is saved (FM-BK-12)', async () => {
    await expect(view.root.getByText(t('web.booking.freezer.notFreezable', [product.name]), { exact: true }))
      .toBeVisible();
    await view.press();
    await expect(view.root.getByText(t('web.booking.freezer.required'), { exact: true })).toBeVisible();
    await expect(view.root).toBeVisible();
    expect(await stock.stored(bought.entry)).toMatchObject({ dueDate: SOONER, location: { id: counter.id } });
  });

  await test.step('confirmed, the entry has the due date of the view (FM-BK-12, D57)', async () => {
    await app.field('web.booking.freezer.confirm', view.root).check();
    await expect(view.entries).toContainText(t('web.booking.change.freezing'));
    const shown = await view.entries.innerText();
    daysMeanwhile.push(clock.today()); // another one only at midnight
    const dueDate = daysMeanwhile.map((day) => daysAfter(day, dueDaysAfterFreezing))
      .find((day) => shown.includes(dateIn('en', day))) ?? 'none of these days';
    await view.expectPlanned(entry, 'transfer', [t('web.booking.change.move', [counter.name, freezer.name]),
      t('web.booking.change.freezing'),
      t('web.stockEntries.save.more',
        [t('web.booking.change.due', [dateIn('en', SOONER), dateIn('en', dueDate)])]),
      t('web.booking.freezer.notFreezable', [product.name]), t('web.booking.freezer.confirm')]);
    await view.book(t('web.booking.done.transfer', [stockPage.subject(entry.amount)]));
    await stockPage.open();
    await stockPage.filterByLocation(freezer);
    await stockPage.expectEntries([{ ...entry, location: freezer, dueDate }]);
  });
});
