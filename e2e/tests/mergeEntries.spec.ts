import { App } from '../support/app';
import { dateIn, priceIn } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import { StockPage, type ShownEntry } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const [BOUGHT_FIRST, BOUGHT_LATER] = ['2026-01-05', '2026-02-10'];
/** Far enough away that no entry of these tests is ever reported as expiring. */
const [SOONER, LATER] = ['2098-03-01', '2099-05-31'];

test('Q-QA-5 W20.3 W03.2 W03.4 W00.8 W21.2 FM-BK-3 FM-BK-14 D61 D75: two entries become one with the sum of their '
  + 'amounts, the due date chosen and the mean price, as the dialog has said; "undo" brings both back', async ({
  app, context, masterData, page, stock, texts, users,
}) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE', 'JOURNAL_READ'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const jar = await masterData.unit('Jar', 'COUNT');
  const pantry = await masterData.location('Pantry');
  const product = await masterData.product(uniqueName('Honey'), jar);
  // 6 for 3.00 and 4 for 5.00: ten are worth 8.00, 0.80 each, which is not the mean of 0.50 and 1.25.
  const large = { amount: 6, location: pantry, purchasedOn: BOUGHT_LATER, dueDate: SOONER, priceOfOne: 0.5 };
  const small = { amount: 4, location: pantry, purchasedOn: BOUGHT_FIRST, dueDate: LATER, priceOfOne: 1.25 };
  const merged = { ...large, amount: 10, purchasedOn: BOUGHT_FIRST, dueDate: LATER, priceOfOne: 0.8 };
  const worth = (entry: Required<Pick<ShownEntry, 'amount' | 'priceOfOne'>>): number => entry.amount * entry.priceOfOne;
  // The small one is the first in every other way, so that nothing but its amount makes the large one the target.
  for (const { priceOfOne, ...entry } of [small, large]) {
    await stock.purchase(product, { ...entry, unit: jar, price: entry.amount * priceOfOne });
  }
  const stockPage = new StockPage(german, 'de', product, jar);
  const { amount, subject } = stockPage;

  const confirmation = await test.step('the dialog says before the press what becomes of the two', async () => {
    await page.goto('/');
    await stockPage.open();
    await stockPage.expectEntries([large, small]);
    const dialog = await stockPage.startMerge([small, large]);
    for (const entry of [large, small]) {
      await expect(dialog.root.getByRole('checkbox', { name: stockPage.choiceOf(entry), exact: true })).toBeChecked();
    }
    // FM-BK-14: into the larger one, with the earliest date, unless the user says something else.
    await expect(dialog.root.getByRole('radio', { name: stockPage.choiceOf(large), exact: true })).toBeChecked();
    const choice = (key: string, date: string) => dialog.root.getByRole('radio',
      { name: t('web.booking.date.ofChoice', [t(key), dateIn('de', date)]), exact: true });
    await expect(choice('web.booking.date.earliest', SOONER)).toBeChecked();
    await expect(dialog.input('web.booking.date.due')).toHaveValue(SOONER);
    await expect(dialog.input('web.bookings.split.opened')).toBeEnabled();
    await expect(dialog.input('web.bookings.split.opened')).not.toBeChecked();
    const effects = dialog.effects('web.bookings.merge.effect');
    const becomes = [t('web.bookings.merge.becomes', [amount(10)]), t('web.bookings.merge.value',
      [priceIn('de', worth(merged)), priceIn('de', merged.priceOfOne), jar.abbreviation])];
    const besides = [t('web.bookings.merge.purchasedOn', [dateIn('de', BOUGHT_FIRST)]),
      t('web.bookings.merge.noContainer'),
      t('web.bookings.merge.closes', [t('web.bookings.merge.entry', [stockPage.placeOf(small), amount(4)])])];
    await expect(effects).toHaveText([...becomes, ...besides]);

    await choice('web.booking.date.latest', LATER).check();
    await expect(dialog.input('web.booking.date.due')).toHaveValue(LATER);
    await expect(effects).toHaveText([...becomes,
      t('web.booking.change.due', [dateIn('de', SOONER), dateIn('de', LATER)]), ...besides]);
    return await dialog.book(subject(10));
  });

  // It stays while the mouse is on it (W00.8): what was booked is looked at in another tab of the browser.
  await confirmation.hover();
  await stockPage.expectEntries([merged]);
  const beside = new App(await context.newPage(), texts, 'de');
  const stockBeside = new StockPage(beside, 'de', product, jar);
  const journal = new JournalPage(beside, 'de');
  const added = worth(merged) - worth(large);

  await test.step('the stock page shows the one entry, the journal what became of both', async () => {
    await stockBeside.openByAddress();
    await stockBeside.expectEntries([merged]);
    await beside.page.goto(`/journal?productId=${product.id}`);
    await journal.expectRows('MERGE', product, [
      { amount: 4, before: 6, unit: jar, location: pantry, dueDates: [SOONER, LATER], value: added },
      { amount: -4, before: 4, unit: jar, location: pantry, value: -worth(small) }]);
  });

  await test.step('"undo" makes two of it again, each as it was', async () => {
    await german.button('web.booking.undo.label', confirmation).click();
    await expect(page.getByText(t('web.booking.undo.done', [t('web.booking.done.merge', [subject(10)])])))
      .toBeVisible();
    await stockPage.expectEntries([large, small]);
    await beside.page.goto(`/journal?productId=${product.id}`);
    await journal.expectReversed('MERGE', product, 2);
    await journal.expectRows('REVERSAL', product, [
      { amount: -4, before: 10, unit: jar, location: pantry, dueDates: [LATER, SOONER], value: -added,
        isReversal: true },
      { amount: 4, before: 0, unit: jar, location: pantry, value: worth(small), isReversal: true }]);
  });
});

test('Q-QA-5 W20.3 FM-BK-14 D75: what an opened entry is merged into is opened, and the dialog does not let the user '
  + 'say otherwise', async ({ app, masterData, page, stock, t, users }) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK'] });
  const jar = await masterData.unit('Jar', 'COUNT');
  const pantry = await masterData.location('Pantry');
  const product = await masterData.product(uniqueName('Jam'), jar);
  const placed = { location: pantry, purchasedOn: BOUGHT_FIRST, dueDate: LATER };
  const closed = { ...placed, amount: 3 };
  const opened = { ...placed, amount: 1, opened: true };
  await stock.purchase(product, { ...opened, unit: jar });
  await stock.purchase(product, { ...closed, unit: jar });
  const stockPage = new StockPage(app, 'en', product, jar);

  await page.goto('/');
  await stockPage.open();
  await stockPage.expectEntries([closed, opened]);
  const dialog = await stockPage.startMerge([opened, closed]);
  await expect(dialog.root.getByRole('radio', { name: stockPage.choiceOf(closed), exact: true })).toBeChecked();
  const mark = dialog.input('web.bookings.split.opened');
  await expect(mark).toBeChecked();
  await expect(mark).toBeDisabled();
  await expect(mark).toHaveAccessibleDescription(t('web.bookings.merge.openedShare'));
  await expect(dialog.effects('web.bookings.merge.effect').filter({ hasText: t('web.bookings.merge.opened') }))
    .toHaveCount(1);
  await dialog.book(stockPage.subject(4));
  await stockPage.expectEntries([{ ...opened, amount: 4 }]);
});
