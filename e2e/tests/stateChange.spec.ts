import { App } from '../support/app';
import { BookingPage } from '../support/booking';
import { dateIn, daysAfter, priceIn } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import { onlyInOrder } from '../support/patterns';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const PURCHASED_ON = '2026-01-05';
/** Far enough away that no entry of these tests is ever reported as expiring; so is the day the action leads to. */
const DUE = '2099-05-31';
const DAYS_COOKED = 10_000;

test('Q-QA-5 W20.4 W03.2 W03.7 W00.8 W21.2 FM-BK-3 FM-BK-15 FM-ST-1 FM-ST-3 FM-ST-4 D61: a part of an entry changes '
  + 'its state with the amount, place, due date and value the dialog has said, and is not opened as the rest is; '
  + '"undo" makes one entry again', async ({
  app, clock, context, masterData, page, stock, texts, users,
}) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE', 'JOURNAL_READ'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const portion = await masterData.unit('Portion', 'COUNT');
  const [pantry, fridge] = await Promise.all([masterData.location('Pantry'),
    masterData.location('Fridge', 'COOLING')]);
  const [cooked, mashed] = await Promise.all([masterData.state('Cooked'), masterData.state('Mashed')]);
  const [cook, mash] = await Promise.all([masterData.action('Cook'), masterData.action('Mash')]);
  const product = await masterData.product(uniqueName('Rice'), portion);
  await masterData.transition(product, { action: cook, to: cooked, dueDays: DAYS_COOKED, target: fridge,
    yieldFactor: 2 });
  await masterData.transition(product, { action: mash, from: cooked, to: mashed });
  const raw = { amount: 10, location: pantry, purchasedOn: PURCHASED_ON, dueDate: DUE, opened: true,
    priceOfOne: 0.4 };
  const { priceOfOne, ...bought } = raw;
  await stock.purchase(product, { ...bought, unit: portion, price: raw.amount * priceOfOne });
  const rest = { ...raw, amount: 6 };
  // What 4 of 0.40 were worth is what the 8 are worth that come out of them (FM-ST-4).
  const [taken, value] = [4, 1.6];
  const result = { ...raw, amount: 8, location: fridge, state: cooked, dueDate: '', opened: false,
    priceOfOne: 0.2 };
  const stockPage = new StockPage(german, 'de', product, portion);
  const { amount, subject } = stockPage;
  /** The confirmation names what went in, as it was entered. */
  const changed = subject(taken);

  const confirmation = await test.step('the dialog offers the action and says what comes out', async () => {
    await page.goto('/');
    await stockPage.open();
    await stockPage.expectEntries([raw]);
    const daysMeanwhile = [clock.today()];
    const dialog = await stockPage.startStateChange(raw, cook);
    const label = t('web.bookings.stateChange.action');
    await expect(dialog.root.getByRole('radiogroup', { name: label })).toHaveText(
      onlyInOrder([label, t('web.bookings.stateChange.actionTo', [cook.name, cooked.name])]));
    await dialog.input('web.bookings.stateChange.whole').uncheck();
    await dialog.input('web.booking.amount.amount').fill(String(taken));
    await expect(dialog.input('web.bookings.stateChange.result')).toHaveValue(String(result.amount));
    await expect(dialog.input('web.booking.record.location')).toHaveValue(String(fridge.id));
    const due = dialog.input('web.booking.date.due');
    await expect(due).not.toHaveValue('');
    await expect(due).not.toHaveValue(DUE);
    result.dueDate = await due.inputValue();
    daysMeanwhile.push(clock.today()); // another one only at midnight
    expect(daysMeanwhile.map((day) => daysAfter(day, DAYS_COOKED))).toContain(result.dueDate);
    await expect(dialog.effects('web.bookings.stateChange.effect')).toHaveText([
      t('web.bookings.stateChange.effectPart', [amount(taken), amount(result.amount), cooked.name]),
      t('web.bookings.stateChange.rest', [amount(rest.amount), pantry.name]),
      t('web.bookings.stateChange.valueAndPrice',
        [priceIn('de', value), priceIn('de', result.priceOfOne), portion.abbreviation]),
      t('web.booking.change.move', [pantry.name, fridge.name]),
      t('web.booking.change.due', [dateIn('de', DUE), dateIn('de', result.dueDate)]),
      t('web.bookings.stateChange.unopened')]);
    return await dialog.book(changed);
  });

  // It stays while the mouse is on it (W00.8): what was booked is looked at in another tab of the browser.
  await confirmation.hover();
  await stockPage.expectEntries([rest, result]);
  const beside = new App(await context.newPage(), texts, 'de');
  const stockBeside = new StockPage(beside, 'de', product, portion);
  const journal = new JournalPage(beside, 'de');
  const fresh = t('web.journal.withoutState');

  await test.step('the rest is as it was, the part cooked in the fridge; the journal shows both', async () => {
    await stockBeside.openByAddress();
    await stockBeside.expectEntries([rest, result]);
    await beside.page.goto(`/journal?productId=${product.id}`);
    // Below the amount of the part the journal says today that these 8 "went in", where 4 did (reported, M2-E3).
    await journal.expectRows('STATE_CHANGE', product, [
      { amount: -taken, before: raw.amount, wentIn: taken, unit: portion, location: pantry, states: [],
        value: -value },
      { amount: result.amount, isAmountAlone: true, unit: portion, location: pantry, movedTo: fridge,
        states: [fresh, cooked.name], dueDates: [DUE, result.dueDate], value }]);
  });

  await test.step('"undo" makes one entry of it again', async () => {
    await german.button('web.booking.undo.label', confirmation).click();
    await expect(page.getByText(t('web.booking.undo.done', [t('web.booking.done.stateChange', [changed])])))
      .toBeVisible();
    await stockPage.expectEntries([raw]);
    await beside.page.goto(`/journal?productId=${product.id}`);
    await journal.expectReversed('STATE_CHANGE', product, 2);
    await journal.expectRows('REVERSAL', product, [
      { amount: taken, before: rest.amount, unit: portion, location: pantry, states: [], value,
        isReversal: true },
      { amount: -result.amount, before: result.amount, unit: portion, location: fridge,
        states: [cooked.name], value: -value, isReversal: true }]);
  });
});

test('Q-QA-5 W20.4 FM-ST-3: for an entry in a state from which nothing is maintained the menu offers no state change, '
  + 'and the page says so and has nothing to book', async ({ app, masterData, page, stock, t, users }) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK'] });
  const portion = await masterData.unit('Portion', 'COUNT');
  const pantry = await masterData.location('Pantry');
  const [cooked, cook] = await Promise.all([masterData.state('Cooked'), masterData.action('Cook')]);
  const product = await masterData.product(uniqueName('Beans'), portion);
  await masterData.transition(product, { action: cook, to: cooked });
  const raw = { amount: 5, location: pantry, purchasedOn: PURCHASED_ON, dueDate: DUE };
  const done = { ...raw, amount: 3, state: cooked };
  await stock.purchase(product, { ...raw, unit: portion });
  const { entry } = await stock.purchase(product, { ...raw, amount: done.amount, unit: portion });
  await stock.changeState(entry, cook);
  const stockPage = new StockPage(app, 'en', product, portion);

  await test.step('the menu of the raw one offers the action, that of the cooked one none', async () => {
    await page.goto('/');
    await stockPage.open();
    await stockPage.expectEntries([raw, done]);
    const heading = t('web.booking.stateChange');
    const menu = await stockPage.openMenu(raw);
    await expect(menu.getByText(heading, { exact: true })).toBeVisible();
    await expect(menu.getByRole('menuitem', { name: cook.name, exact: true })).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(menu).toHaveCount(0);
    await stockPage.openMenu(done);
    await expect(menu.getByRole('menuitem', { name: t('web.booking.amount'), exact: true })).toBeVisible();
    await expect(menu.getByText(heading, { exact: true })).toHaveCount(0);
    await expect(menu.getByRole('menuitem', { name: cook.name, exact: true })).toHaveCount(0);
    await page.keyboard.press('Escape');
  });

  await test.step('the page under "Bookings" says so for the cooked one', async () => {
    const form = await BookingPage.open(app, 'stateChange');
    await form.chooseProduct(product);
    const book = app.button('web.bookings.stateChange.book', form.root);
    await form.root.getByRole('radio', { name: stockPage.choiceOf(raw), exact: true }).check();
    await expect(book).toBeVisible();
    await form.root.getByRole('radio', { name: stockPage.choiceOf(done), exact: true }).check();
    await expect(form.root.getByText([t('web.bookings.stateChange.none', [cooked.name]),
      t('web.bookings.stateChange.maintainedAt')].join(' '), { exact: true })).toBeVisible();
    await expect(form.root.getByRole('radiogroup', { name: t('web.bookings.stateChange.action') })).toHaveCount(0);
    await expect(book).toHaveCount(0);
  });
});
