import { BookingPage } from '../support/booking';
import { dateIn, daysAfter, priceIn } from '../support/formats';
import { INSTALLATION_LANGUAGE } from '../support/stack';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const PURCHASED_ON = '2026-01-05';
/** Far enough away that no entry of this test is ever reported as expiring. */
const [SOONER, LATER] = ['2098-03-01', '2099-05-31'];

test('Q-QA-5 W03.2 W03.3 W03.7 W19.2 W19.3 W19.4 W20.1 W20.2 W00.8 FM-S-4 FM-S-7 FM-BK-8 FM-BK-9 FM-BK-10 FM-BK-11 '
  + 'FM-BK-12 FM-BK-13 FM-BK-16: every booking about two entries shows what it will do, and the stock page what it did',
async ({
  app, clock, masterData, page, stock, texts, users,
}) => {
  await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const shipped = texts.in(INSTALLATION_LANGUAGE);
  const piece = await masterData.unit('Jar', 'COUNT');
  const [pantry, kitchen, cellar, freezer] = await Promise.all([masterData.location('Pantry'),
    masterData.location('Kitchen'), masterData.location('Cellar'), masterData.location('Freezer', 'FREEZER')]);
  const dueDaysAfterFreezing = 1000;
  const product = await masterData.product(uniqueName('Beans'), piece,
    { consumeLocationId: kitchen.id, freezable: false, dueDaysAfterFreezing });
  const bought = { unit: piece, location: pantry, purchasedOn: PURCHASED_ON };
  const price = { ofAll: 3, ofOne: 0.5 };
  await stock.purchase(product, { ...bought, amount: 6, dueDate: LATER, price: price.ofAll });
  await stock.purchase(product, { ...bought, amount: 10, dueDate: SOONER });
  const placed = { location: pantry, purchasedOn: PURCHASED_ON };
  const sooner = { ...placed, amount: 10, dueDate: SOONER };
  const later = { ...placed, amount: 6, dueDate: LATER };
  // What was bought without a price is worth what the product cost last (FM-S-7).
  const stockPage = new StockPage(german, 'de', product, piece, { priceOfOne: price.ofOne });
  const { amount, subject } = stockPage;

  await page.goto('/');
  await stockPage.open();
  await stockPage.expectEntries([sooner, later]);

  await test.step('consume more than the first entry has, and undo it (W19.2, FM-S-4, FM-BK-8, W00.8)', async () => {
    const dialog = await stockPage.startFromMenu('consumption', later);
    await dialog.input('web.booking.amount.amount').fill('12');
    await dialog.expectChoices([t('web.bookings.consumption.useFirst'), stockPage.choiceOf(sooner, 10),
      stockPage.choiceOf(later, 2)]);
    const booked = [subject(10), subject(2)].join(', ');
    const confirmation = await dialog.book(booked);
    await stockPage.expectEntries([{ ...later, amount: 4 }]);

    await german.button('web.booking.undo.label', confirmation).click();
    const consumed = t('web.booking.done.consumption', [booked]);
    await expect(page.getByText(t('web.booking.undo.done', [consumed]))).toBeVisible();
    await stockPage.expectEntries([sooner, later]);
  });

  const good = { ...later, amount: 5 };

  await test.step('one jar is spoiled (W19.3, FM-BK-9)', async () => {
    const dialog = await stockPage.start('spoilage', later);
    await dialog.input('web.bookings.spoilage.whole').uncheck();
    await dialog.input('web.booking.amount.amount').fill('1');
    await dialog.input('web.bookings.spoilage.reason')
      .selectOption({ label: shipped('common.key.SPOILAGE_REASON_MOULD') });
    await expect(dialog.root.getByText(t('web.bookings.spoilage.value', [priceIn('de', price.ofOne)]))).toBeVisible();
    await dialog.book(subject(1));
    await stockPage.expectEntries([sooner, good]);
  });

  const unopened = { ...sooner, amount: 8 };
  const opened = { ...sooner, amount: 2, opened: true, location: kitchen };

  await test.step('open two under "Bookings"; they go where they are used (W19.4, W00.2, FM-BK-10)', async () => {
    const dialog = await BookingPage.open(german, 'opening');
    await dialog.chooseProduct(product);
    await dialog.expectChoices([stockPage.choiceOf(sooner), stockPage.choiceOf(good)]);
    await dialog.root.getByRole('radio', { name: stockPage.choiceOf(sooner) }).check();
    await dialog.input('web.bookings.opening.whole').uncheck();
    await dialog.input('web.booking.amount.amount').fill('2');
    await dialog.input('web.bookings.opening.moveToConsume', [kitchen.name]).check();
    await expect(dialog.effects('web.bookings.opening.effect')).toHaveText([
      t('web.bookings.opening.effectPart', [amount(2), amount(8)]),
      t('web.booking.change.move', [pantry.name, kitchen.name])]);
    await dialog.book(subject(2));
    await stockPage.open();
    await stockPage.expectEntries([unopened, opened, good]);
  });

  const moved = { ...good, location: cellar };

  await test.step('move a whole entry (W20.1, FM-BK-11)', async () => {
    const dialog = await stockPage.start('transfer', good);
    await dialog.input('web.bookings.transfer.whole').check();
    await dialog.input('web.bookings.transfer.target').selectOption({ label: cellar.name });
    await expect(dialog.effects('web.bookings.transfer.effect')).toHaveText([
      t('web.bookings.transfer.effectWhole', [amount(5)]),
      t('web.booking.change.move', [pantry.name, cellar.name])]);
    await dialog.book(subject(5));
    await stockPage.expectEntries([unopened, opened, moved]);
  });

  const rest = { ...unopened, amount: 5 };
  const part = { ...unopened, amount: 3, location: cellar };

  await test.step('split off a part for another place (W20.2, FM-BK-13)', async () => {
    const dialog = await stockPage.start('split', unopened);
    await dialog.input('web.booking.amount.amount').fill('3');
    await dialog.input('web.booking.record.location').selectOption({ label: cellar.name });
    await expect(dialog.effects('web.bookings.split.effect', ['1'])).toHaveText([
      t('web.bookings.split.becomes', [amount(3)]), t('web.booking.change.move', [pantry.name, cellar.name])]);
    await expect(dialog.effects('web.bookings.split.rest'))
      .toHaveText([t('web.bookings.split.stays', [amount(5), pantry.name])]);
    await dialog.book(subject(3));
    await stockPage.expectEntries([rest, part, opened, moved]);
  });

  const frozen = { ...part, location: freezer, dueDate: '' };

  await test.step('freeze the part, which is not meant for it: only when confirmed (FM-BK-12)', async () => {
    const daysMeanwhile = [clock.today()];
    const dialog = await stockPage.start('transfer', part);
    await dialog.input('web.bookings.transfer.whole').check();
    await dialog.input('web.bookings.transfer.target').selectOption({ label: freezer.name });
    await expect(dialog.root.getByText(t('web.booking.freezer.notFreezable', [product.name]))).toBeVisible();
    await dialog.input('web.booking.freezer.confirm').check();
    const due = dialog.input('web.booking.date.due');
    await expect(due).not.toHaveValue('');
    await expect(due).not.toHaveValue(SOONER);
    frozen.dueDate = await due.inputValue();
    daysMeanwhile.push(clock.today()); // another one only at midnight
    expect(daysMeanwhile.map((day) => daysAfter(day, dueDaysAfterFreezing))).toContain(frozen.dueDate);
    await expect(dialog.effects('web.bookings.transfer.effect')).toHaveText([
      t('web.bookings.transfer.effectWhole', [amount(3)]),
      t('web.booking.change.move', [cellar.name, freezer.name]),
      t('web.booking.change.freezing'),
      t('web.booking.change.due', [dateIn('de', SOONER), dateIn('de', frozen.dueDate)])]);
    await dialog.book(subject(3));
    await stockPage.expectEntries([rest, frozen, opened, moved]);
  });

  await test.step('one less was counted (W03.7, FM-BK-16)', async () => {
    const dialog = await stockPage.startFromMenu('amount', rest);
    await dialog.input('web.bookings.correction.counted').fill('4');
    await dialog.input('web.bookings.correction.reason')
      .selectOption({ label: shipped('common.key.INVENTORY_REASON_COUNT_CORRECTION') });
    await expect(dialog.effects('web.bookings.correction.effect')).toHaveText([
      t('web.bookings.correction.amount', [amount(5), amount(4)]), t('web.bookings.correction.less', [amount(1)])]);
    await dialog.book(subject(4));
    await stockPage.expectEntries([{ ...rest, amount: 4 }, frozen, opened, moved]);
  });

  await test.step('by product, the page counts all of it and names the next due date (W03.2)', async () => {
    await page.getByRole('radio', { name: t('web.stock.byProduct'), exact: true }).check();
    const line = german.region('web.stock.title').getByRole('row').filter({ hasText: product.name });
    await expect(line).toHaveCount(1);
    await expect(line.getByRole('cell', { name: amount(14) })).toBeVisible();
    await expect(line.getByRole('cell', { name: dateIn('de', frozen.dueDate), exact: true })).toBeVisible();
    await expect(line.getByRole('cell', { name: priceIn('de', 14 * price.ofOne), exact: true })).toBeVisible();
  });
});
